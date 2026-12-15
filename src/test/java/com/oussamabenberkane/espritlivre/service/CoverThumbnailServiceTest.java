package com.oussamabenberkane.espritlivre.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.abort;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.luciad.imageio.webp.WebPWriteParam;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoverThumbnailServiceTest {

    @TempDir
    Path media;

    private ImageConversionService imageConversionService;

    private CoverThumbnailService service;

    private Path books;

    @BeforeEach
    void setUp() throws IOException {
        imageConversionService = new ImageConversionService();
        service = new CoverThumbnailService(imageConversionService, media.resolve("thumbnails").toString());
        books = Files.createDirectories(media.resolve("books"));
        // The WebP library ships its native part for Linux, Windows and Intel Macs only:
        // elsewhere (Apple Silicon without Rosetta) these tests cannot make any WebP file
        try {
            imageConversionService.convertToWebP(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), 0.8f);
        } catch (LinkageError e) {
            abort("WebP native library not available on this machine: " + e);
        }
    }

    @Test
    void requestedWidth_isRoundedUpToAnAllowedWidth() {
        assertThat(CoverThumbnailService.allowedWidthFor(null)).isNull();
        assertThat(CoverThumbnailService.allowedWidthFor(0)).isNull();
        assertThat(CoverThumbnailService.allowedWidthFor(-5)).isNull();
        assertThat(CoverThumbnailService.allowedWidthFor(1)).isEqualTo(200);
        assertThat(CoverThumbnailService.allowedWidthFor(200)).isEqualTo(200);
        assertThat(CoverThumbnailService.allowedWidthFor(201)).isEqualTo(400);
        assertThat(CoverThumbnailService.allowedWidthFor(400)).isEqualTo(400);
        assertThat(CoverThumbnailService.allowedWidthFor(600)).isEqualTo(600);
        // Wider than any copy: the original is served
        assertThat(CoverThumbnailService.allowedWidthFor(601)).isNull();
    }

    @Test
    void wideCover_givesALighterCopyAtMostThatWide() throws IOException {
        Path original = writeWebp(books.resolve("cover_1.webp"), cover(1100, 1771));

        Path served = service.smallVersionOf(original, 400);

        assertThat(served).isEqualTo(media.resolve("thumbnails/books/cover_1_w400.webp"));
        BufferedImage copy = ImageIO.read(served.toFile());
        assertThat(copy.getWidth()).isEqualTo(400);
        assertThat(copy.getHeight()).isEqualTo(644);
        assertThat(Files.size(served)).isLessThan(Files.size(original) / 2);
        assertThat(Files.getLastModifiedTime(served).toMillis()).isEqualTo(Files.getLastModifiedTime(original).toMillis());
    }

    @Test
    void copyIsMadeOnceThenReused() throws IOException {
        Path original = writeWebp(books.resolve("cover_2.webp"), cover(900, 1400));
        Path served = service.smallVersionOf(original, 400);
        // Mark the stored copy (keeping its time): a second request must serve it as it is
        Files.write(served, new byte[] { 1, 2, 3 });
        Files.setLastModifiedTime(served, Files.getLastModifiedTime(original));

        Path again = service.smallVersionOf(original, 400);

        assertThat(again).isEqualTo(served);
        assertThat(Files.readAllBytes(again)).isEqualTo(new byte[] { 1, 2, 3 });
    }

    @Test
    void newCover_replacesTheStoredCopy() throws IOException {
        Path original = writeWebp(books.resolve("cover_3.webp"), cover(900, 1400));
        Path served = service.smallVersionOf(original, 400);
        Files.write(served, new byte[] { 1, 2, 3 });
        Files.setLastModifiedTime(served, Files.getLastModifiedTime(original));

        // The admin uploads a new cover under the same name
        writeWebp(original, cover(1000, 1500));
        Files.setLastModifiedTime(original, FileTime.fromMillis(Files.getLastModifiedTime(original).toMillis() + 60_000));
        Path again = service.smallVersionOf(original, 400);

        BufferedImage copy = ImageIO.read(again.toFile());
        assertThat(copy.getWidth()).isEqualTo(400);
        assertThat(copy.getHeight()).isEqualTo(600);
    }

    @Test
    void narrowCover_isServedAsItIs() throws IOException {
        Path original = writeWebp(books.resolve("cover_4.webp"), cover(319, 522));

        Path served = service.smallVersionOf(original, 400);

        assertThat(Files.readAllBytes(served)).isEqualTo(Files.readAllBytes(original));
    }

    @Test
    void transparentImage_keepsItsTransparency() throws IOException {
        BufferedImage photo = new BufferedImage(900, 900, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = photo.createGraphics();
        g.setColor(new Color(200, 30, 30, 255));
        g.fillOval(100, 100, 700, 700);
        g.dispose();
        Path packs = Files.createDirectories(media.resolve("book-packs"));
        Path original = packs.resolve("pack_1.webp");
        try {
            writeLosslessWebp(original, photo);
        } catch (IOException | RuntimeException e) {
            abort("This WebP library cannot write transparent images: " + e.getMessage());
        }
        assumeTrue(ImageIO.read(original.toFile()).getColorModel().hasAlpha(), "WebP library keeps transparency");

        Path served = service.smallVersionOf(original, 400);

        assertThat(Files.readAllBytes(served)).isEqualTo(Files.readAllBytes(original));
    }

    @Test
    void olderPngCover_isServedAsItIs() throws IOException {
        Path original = books.resolve("cover_8.png");
        ImageIO.write(cover(1100, 1771), "png", original.toFile());

        assertThat(service.smallVersionOf(original, 400)).isEqualTo(original);
    }

    @Test
    void unreadableOrMissingCover_servesTheOriginal() throws IOException {
        Path broken = Files.write(books.resolve("cover_5.webp"), new byte[] { 0, 1, 2, 3, 4, 5 });
        Path missing = books.resolve("cover_6.webp");

        assertThat(service.smallVersionOf(broken, 400)).isEqualTo(broken);
        assertThat(service.smallVersionOf(missing, 400)).isEqualTo(missing);
    }

    @Test
    void noWidthOrTooWide_servesTheOriginal() throws IOException {
        Path original = writeWebp(books.resolve("cover_7.webp"), cover(1100, 1771));

        assertThat(service.smallVersionOf(original, null)).isEqualTo(original);
        assertThat(service.smallVersionOf(original, 2000)).isEqualTo(original);
        assertThat(Files.exists(media.resolve("thumbnails"))).isFalse();
    }

    /** A cover-like picture: gradient, text and grain, so it does not compress to almost nothing. */
    private static BufferedImage cover(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(20, 40, 90), width, height, new Color(220, 180, 90)));
        g.fillRect(0, 0, width, height);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SERIF, Font.BOLD, width / 10));
        g.drawString("Esprit Livre", width / 10, height / 3);
        g.dispose();
        Random random = new Random(42);
        for (int i = 0; i < width * height / 4; i++) {
            image.setRGB(random.nextInt(width), random.nextInt(height), random.nextInt(0xFFFFFF));
        }
        return image;
    }

    private Path writeWebp(Path path, BufferedImage image) throws IOException {
        return Files.write(path, imageConversionService.convertToWebP(image, 0.95f));
    }

    /** Lossless WebP keeps the alpha channel (the app's own conversion flattens it on white). */
    private static Path writeLosslessWebp(Path path, BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByMIMEType("image/webp").next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(path.toFile())) {
            writer.setOutput(out);
            WebPWriteParam param = new WebPWriteParam(writer.getLocale());
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionType(param.getCompressionTypes()[1]); // "Lossless"
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return path;
    }
}
