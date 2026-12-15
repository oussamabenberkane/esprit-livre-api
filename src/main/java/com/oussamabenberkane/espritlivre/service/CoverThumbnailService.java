package com.oussamabenberkane.espritlivre.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Smaller copies of cover images, for the places where a cover is shown small (cards, cart, lists).
 * <p>
 * A cover uploaded from the admin can be 1100 px wide and weigh 240 KB, while a book card shows it
 * about 150 px wide. Asking for a width (for example {@code ?w=400}) returns a copy that is at most
 * that wide. The copy is made once, on first request, and kept on disk next to the media files;
 * it is made again only when the original file changes (its modification time differs).
 * <p>
 * The original is served instead when it is not a WebP file, when it is already narrow enough,
 * when it has transparency (pack photos floating on a coloured page), when the copy would not be
 * lighter, or if anything goes wrong: a cover is never broken by this service.
 */
@Service
public class CoverThumbnailService {

    private static final Logger LOG = LoggerFactory.getLogger(CoverThumbnailService.class);

    /** Widths a copy can be made at. A requested width is rounded up to the next one. */
    static final int[] ALLOWED_WIDTHS = { 200, 400, 600 };

    private static final float THUMBNAIL_QUALITY = 0.80f;

    /** Copies made at the same time, to keep memory and CPU use low when many are needed at once. */
    private static final int MAX_PARALLEL_RESIZES = 2;

    private final ImageConversionService imageConversionService;

    private final Path thumbnailsRoot;

    private final ConcurrentHashMap<Path, Object> locks = new ConcurrentHashMap<>();

    private final Semaphore resizePermits = new Semaphore(MAX_PARALLEL_RESIZES);

    public CoverThumbnailService(
        ImageConversionService imageConversionService,
        @Value("${media.thumbnails-dir:${media.root-dir:src/main/resources/media}/thumbnails}") String thumbnailsDir
    ) {
        this.imageConversionService = imageConversionService;
        this.thumbnailsRoot = Path.of(thumbnailsDir);
    }

    /**
     * Round a requested width up to one of {@link #ALLOWED_WIDTHS}.
     *
     * @param requestedWidth the width asked for, in pixels
     * @return the width to make the copy at, or {@code null} to serve the original
     */
    static Integer allowedWidthFor(Integer requestedWidth) {
        if (requestedWidth == null || requestedWidth <= 0) {
            return null;
        }
        for (int width : ALLOWED_WIDTHS) {
            if (requestedWidth <= width) {
                return width;
            }
        }
        return null;
    }

    /**
     * Get the file to serve for an image shown at most {@code requestedWidth} pixels wide.
     *
     * @param original the original image file
     * @param requestedWidth the width asked for, in pixels (may be {@code null})
     * @return a stored smaller copy, or the original itself
     */
    public Path smallVersionOf(Path original, Integer requestedWidth) {
        Integer width = allowedWidthFor(requestedWidth);
        // Copies are WebP files: an older JPEG or PNG image is served as it is
        if (width == null || !original.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".webp")) {
            return original;
        }
        try {
            FileTime originalTime = Files.getLastModifiedTime(original);
            Path copy = copyPathFor(original, width);
            if (isUpToDate(copy, originalTime)) {
                return copy;
            }
            synchronized (locks.computeIfAbsent(copy, key -> new Object())) {
                // Another request may have made it while this one was waiting
                if (isUpToDate(copy, originalTime)) {
                    return copy;
                }
                makeCopy(original, originalTime, copy, width);
                return copy;
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            // LinkageError: the WebP library relies on a native part; if it cannot load on this
            // machine, conversions throw an Error, and the cover must still be served
            LOG.warn("Could not make a {} px copy of {}, serving the original: {}", width, original, e.toString());
            return original;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return original;
        }
    }

    private Path copyPathFor(Path original, int width) {
        String filename = original.getFileName().toString();
        int dot = filename.lastIndexOf('.');
        String baseName = dot > 0 ? filename.substring(0, dot) : filename;
        Path folder = original.getParent() != null && original.getParent().getFileName() != null
            ? thumbnailsRoot.resolve(original.getParent().getFileName().toString())
            : thumbnailsRoot;
        return folder.resolve(baseName + "_w" + width + ".webp");
    }

    /** A copy is up to date when it carries the same modification time as its original. */
    private static boolean isUpToDate(Path copy, FileTime originalTime) throws IOException {
        return Files.isRegularFile(copy) && Files.getLastModifiedTime(copy).toMillis() == originalTime.toMillis();
    }

    private void makeCopy(Path original, FileTime originalTime, Path copy, int width) throws IOException, InterruptedException {
        resizePermits.acquire();
        byte[] bytes;
        try {
            bytes = smallerImageBytes(original, width);
        } finally {
            resizePermits.release();
        }

        Files.createDirectories(copy.getParent());
        Path temp = Files.createTempFile(copy.getParent(), copy.getFileName().toString(), ".tmp");
        try {
            Files.write(temp, bytes);
            // The copy carries its original's time: a new original (another time) makes it out of date
            Files.setLastModifiedTime(temp, originalTime);
            try {
                Files.move(temp, copy, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, copy, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        LOG.debug("Stored a {} px copy of {} ({} bytes)", width, original.getFileName(), bytes.length);
    }

    /**
     * The bytes to store as the copy: the resized image, or the original's own bytes when resizing
     * would not help (already narrow enough, transparent, or not lighter once resized).
     */
    private byte[] smallerImageBytes(Path original, int width) throws IOException {
        byte[] originalBytes = Files.readAllBytes(original);
        BufferedImage image = ImageIO.read(original.toFile());
        if (image == null) {
            throw new IOException("Unreadable image");
        }
        if (image.getWidth() <= width || image.getColorModel().hasAlpha()) {
            return originalBytes;
        }
        int height = Math.max(1, Math.round((float) image.getHeight() * width / image.getWidth()));
        byte[] resized = imageConversionService.convertToWebP(resize(image, width, height), THUMBNAIL_QUALITY);
        return resized.length < originalBytes.length ? resized : originalBytes;
    }

    /**
     * Shrink an image with good quality: halve it step by step (bilinear), then a last bicubic step.
     * Going down in one big step would make text on covers look jagged.
     */
    static BufferedImage resize(BufferedImage source, int targetWidth, int targetHeight) {
        BufferedImage current = source;
        int currentWidth = source.getWidth();
        int currentHeight = source.getHeight();
        while (currentWidth / 2 >= targetWidth && currentHeight / 2 >= targetHeight) {
            currentWidth /= 2;
            currentHeight /= 2;
            current = draw(current, currentWidth, currentHeight, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
        if (currentWidth != targetWidth || currentHeight != targetHeight) {
            current = draw(current, targetWidth, targetHeight, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        }
        return current;
    }

    private static BufferedImage draw(BufferedImage source, int width, int height, Object interpolation) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(source, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return target;
    }
}
