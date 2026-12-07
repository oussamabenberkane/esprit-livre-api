package com.oussamabenberkane.espritlivre.service;

import com.oussamabenberkane.espritlivre.domain.Author;
import com.oussamabenberkane.espritlivre.domain.Book;
import com.oussamabenberkane.espritlivre.domain.BookPack;
import com.oussamabenberkane.espritlivre.domain.Tag;
import com.oussamabenberkane.espritlivre.repository.AuthorRepository;
import com.oussamabenberkane.espritlivre.repository.BookPackRepository;
import com.oussamabenberkane.espritlivre.repository.BookRepository;
import com.oussamabenberkane.espritlivre.repository.LikeRepository;
import com.oussamabenberkane.espritlivre.repository.TagRepository;
import com.oussamabenberkane.espritlivre.security.SecurityUtils;
import com.oussamabenberkane.espritlivre.service.dto.BookDTO;
import com.oussamabenberkane.espritlivre.service.dto.BookSuggestionDTO;
import com.oussamabenberkane.espritlivre.service.mapper.BookMapper;
import com.oussamabenberkane.espritlivre.web.rest.errors.BadRequestAlertException;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.oussamabenberkane.espritlivre.domain.enumeration.BookStatus;
import com.oussamabenberkane.espritlivre.service.specs.BookSpecifications;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Service Implementation for managing {@link com.oussamabenberkane.espritlivre.domain.Book}.
 */
@Service
@Transactional
public class BookService {

    private static final Logger LOG = LoggerFactory.getLogger(BookService.class);

    private static final int MAX_SUGGESTIONS_PER_CATEGORY = 5;
    private static final int MAX_TOTAL_SUGGESTIONS = 15;

    private final BookRepository bookRepository;

    @PersistenceContext
    private EntityManager em;

    private final BookMapper bookMapper;

    private final LikeRepository likeRepository;

    private final FileStorageService fileStorageService;

    private final AuthorRepository authorRepository;

    private final TagRepository tagRepository;

    private final BookPackRepository bookPackRepository;

    private final SearchSynonymService searchSynonymService;

    public BookService(
        BookRepository bookRepository,
        BookMapper bookMapper,
        LikeRepository likeRepository,
        FileStorageService fileStorageService,
        AuthorRepository authorRepository,
        TagRepository tagRepository,
        BookPackRepository bookPackRepository,
        SearchSynonymService searchSynonymService
    ) {
        this.bookRepository = bookRepository;
        this.bookMapper = bookMapper;
        this.likeRepository = likeRepository;
        this.fileStorageService = fileStorageService;
        this.authorRepository = authorRepository;
        this.tagRepository = tagRepository;
        this.bookPackRepository = bookPackRepository;
        this.searchSynonymService = searchSynonymService;
    }

    /**
     * Create a new book with cover image.
     *
     * @param bookDTO the book data.
     * @param coverImage the cover image file.
     * @return the persisted entity.
     */
    @Transactional
    public BookDTO createBookWithCover(BookDTO bookDTO, MultipartFile coverImage) {
        LOG.debug("Request to create Book with cover: {}", bookDTO);

        // Validate required fields
        if (bookDTO.getTitle() == null || bookDTO.getTitle().trim().isEmpty()) {
            throw new BadRequestAlertException("Title is required", "book", "titlerequired");
        }

        if (bookDTO.getPrice() == null) {
            throw new BadRequestAlertException("Price is required", "book", "pricerequired");
        }

        if (bookDTO.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestAlertException("Price must be greater than 0", "book", "invalidprice");
        }

        // Set defaults
        if (bookDTO.getStockQuantity() == null) {
            bookDTO.setStockQuantity(1);
        }

        bookDTO.setActive(true);
        bookDTO.setCreatedAt(ZonedDateTime.now());

        // Handle author if provided
        Author author = null;
        if (bookDTO.getAuthor() != null && bookDTO.getAuthor().getId() != null) {
            author = authorRepository.findById(bookDTO.getAuthor().getId())
                .orElseThrow(() -> new BadRequestAlertException("Author not found", "book", "authornotfound"));
        }

        // Create and persist the book first to get an ID
        Book book = bookMapper.toEntity(bookDTO);
        if (author != null) {
            book.setAuthor(author);
        }
        book = bookRepository.saveAndFlush(book); // Use saveAndFlush to ensure ID is generated immediately

        // Store the cover image with the book ID
        try {
            String coverImageUrl = fileStorageService.storeBookCover(coverImage, book.getId());
            book.setCoverImageUrl(coverImageUrl);
            book = bookRepository.save(book);
        } catch (Exception e) {
            // If file storage fails, delete the book and throw exception
            bookRepository.delete(book);
            LOG.error("Failed to store cover image for book", e);
            throw new BadRequestAlertException("Failed to store cover image: " + e.getMessage(), "book", "filestoragefailed");
        }

        return bookMapper.toDto(book);
    }

    /**
     * Save a book.
     *
     * @param bookDTO the entity to save.
     * @return the persisted entity.
     */
    public BookDTO save(BookDTO bookDTO) {
        LOG.debug("Request to save Book : {}", bookDTO);
        Book book = bookMapper.toEntity(bookDTO);
        book = bookRepository.save(book);
        return bookMapper.toDto(book);
    }

    /**
     * Update an existing book with optional cover image.
     *
     * @param bookDTO the book data to update.
     * @param coverImage the cover image file (optional).
     * @return the persisted entity.
     */
    @Transactional
    public BookDTO updateBookWithCover(BookDTO bookDTO, MultipartFile coverImage) {
        LOG.debug("Request to update Book with cover: {}", bookDTO);

        // Validate required fields
        if (bookDTO.getId() == null) {
            throw new BadRequestAlertException("Invalid id", "book", "idnull");
        }

        if (bookDTO.getTitle() == null || bookDTO.getTitle().trim().isEmpty()) {
            throw new BadRequestAlertException("Title is required", "book", "titlerequired");
        }

        if (bookDTO.getPrice() == null) {
            throw new BadRequestAlertException("Price is required", "book", "pricerequired");
        }

        if (bookDTO.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestAlertException("Price must be greater than 0", "book", "invalidprice");
        }

        // Find existing book
        Book existingBook = bookRepository.findById(bookDTO.getId())
            .orElseThrow(() -> new BadRequestAlertException("Entity not found", "book", "idnotfound"));

        // Validate that the book is active
        if (existingBook.getActive() == null || !existingBook.getActive()) {
            throw new BadRequestAlertException("Cannot update inactive book", "book", "bookinactive");
        }

        // Handle author if provided
        if (bookDTO.getAuthor() != null && bookDTO.getAuthor().getId() != null) {
            Author author = authorRepository.findById(bookDTO.getAuthor().getId())
                .orElseThrow(() -> new BadRequestAlertException("Author not found", "book", "authornotfound"));
            existingBook.setAuthor(author);
        } else {
            // Author can be removed
            existingBook.setAuthor(null);
        }

        // Update fields — visibleInCatalog is intentionally excluded: it is immutable after creation
        existingBook.setTitle(bookDTO.getTitle());
        existingBook.setPrice(bookDTO.getPrice());
        existingBook.setStockQuantity(bookDTO.getStockQuantity() != null ? bookDTO.getStockQuantity() : 0);
        existingBook.setLanguage(bookDTO.getLanguage());
        existingBook.setDescription(bookDTO.getDescription());
        existingBook.setDeliveryFee(bookDTO.getDeliveryFee());
        existingBook.setAutomaticDeliveryFee(bookDTO.getAutomaticDeliveryFee());
        existingBook.setPreorderDate(bookDTO.getPreorderDate());
        existingBook.setUpdatedAt(ZonedDateTime.now());

        // Handle cover image if provided
        if (coverImage != null && !coverImage.isEmpty()) {
            String oldCoverImageUrl = existingBook.getCoverImageUrl();

            try {
                // Store new cover image
                String newCoverImageUrl = fileStorageService.storeBookCover(coverImage, existingBook.getId());
                existingBook.setCoverImageUrl(newCoverImageUrl);

                // Delete old cover image if it exists and is different
                if (oldCoverImageUrl != null && !oldCoverImageUrl.equals(newCoverImageUrl)) {
                    fileStorageService.deleteBookCover(oldCoverImageUrl);
                }
            } catch (Exception e) {
                LOG.error("Failed to store new cover image for book", e);
                throw new BadRequestAlertException("Failed to store cover image: " + e.getMessage(), "book", "filestoragefailed");
            }
        }
        // If no cover image provided, keep existing cover

        // Save updated book
        Book updatedBook = bookRepository.save(existingBook);
        return bookMapper.toDto(updatedBook);
    }

    @Transactional(readOnly = true)
    public Page<BookDTO> findAll(
        Pageable pageable,
        String search,
        List<Long> author,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        Long categoryId,
        Long mainDisplayId,
        List<String> language,
        String status,
        Boolean onSale,
        Boolean visibleInCatalog
    ) {
        LOG.debug("Request to get all Books with filters - search: {}, author: {}, priceRange: [{}, {}], categoryId: {}, mainDisplayId: {}, language: {}, status: {}, onSale: {}, visibleInCatalog: {}",
            search, author, minPrice, maxPrice, categoryId, mainDisplayId, language, status, onSale, visibleInCatalog);

        Specification<Book> spec = Specification.where(BookSpecifications.activeOnly());

        if (visibleInCatalog != null) {
            spec = spec.and(BookSpecifications.isVisibleInCatalog(visibleInCatalog));
        }

        // Apply onSale filter if requested
        if (Boolean.TRUE.equals(onSale)) {
            spec = spec.and(BookSpecifications.isOnSale());
        }

        // Apply status filter if provided (case-insensitive)
        BookStatus bookStatus = BookStatus.fromString(status);
        if (bookStatus != null) {
            spec = spec.and(BookSpecifications.hasStatus(bookStatus));
        }

        // Apply search filter if provided
        if (StringUtils.hasText(search)) {
            spec = spec.and(BookSpecifications.searchByText(search, searchSynonymService.resolve(search)));
        }

        // Apply individual filters only if parameters are provided
        if (author != null && !author.isEmpty()) {
            spec = spec.and(BookSpecifications.hasAuthor(author));
        }

        if (minPrice != null || maxPrice != null) {
            spec = spec.and(BookSpecifications.hasPriceBetween(minPrice, maxPrice));
        }

        // Language filtering
        if (language != null && !language.isEmpty()) {
            spec = spec.and(BookSpecifications.hasLanguage(language));
        }

        // Tag filtering - books that have EITHER category OR mainDisplay tag
        if (categoryId != null || mainDisplayId != null) {
            Specification<Book> tagSpec = buildTagSpecification(categoryId, mainDisplayId);
            if (tagSpec != null) {
                spec = spec.and(tagSpec);
            }
        }

        // When mainDisplayId is the sole filter, use native SQL to preserve book_order from the join table.
        // JPA Criteria API joins Book→Tag and cannot ORDER BY the join table's book_order column.
        Page<Book> books;
        if (mainDisplayId != null && !StringUtils.hasText(search) && (author == null || author.isEmpty())
                && categoryId == null && minPrice == null && maxPrice == null
                && (language == null || language.isEmpty()) && bookStatus == null && !Boolean.TRUE.equals(onSale)
                && visibleInCatalog == null) {
            books = bookRepository.findByMainDisplayIdOrdered(mainDisplayId, pageable);
        } else {
            books = bookRepository.findAll(spec, pageable);
        }

        // Create DTOs and then batch fetch all like counts
        Page<BookDTO> bookDTOs = books.map(bookMapper::toDto);

        // Extract book IDs to fetch like counts in batch
        List<Long> bookIds = bookDTOs.getContent().stream()
            .map(BookDTO::getId)
            .collect(Collectors.toList());

        if (!bookIds.isEmpty()) {
            // Get like counts for all books in a single query
            List<Object[]> likeCounts = likeRepository.countByBookIds(bookIds);
            Map<Long, Long> likeCountMap = new HashMap<>();
            for (Object[] result : likeCounts) {
                likeCountMap.put((Long) result[0], (Long) result[1]);
            }

            // Get like status for current user if authenticated
            Map<Long, Boolean> userLikeStatusMap = new HashMap<>();
            SecurityUtils.getCurrentUserLogin().ifPresent(login -> {
                List<Long> userLikedBookIds = likeRepository.findBookIdsLikedByCurrentUser(bookIds);
                for (Long bookId : userLikedBookIds) {
                    userLikeStatusMap.put(bookId, true);
                }
            });

            // Update DTOs with like information
            bookDTOs.getContent().forEach(bookDTO -> {
                bookDTO.setLikeCount(likeCountMap.getOrDefault(bookDTO.getId(), 0L));
                bookDTO.setIsLikedByCurrentUser(userLikeStatusMap.getOrDefault(bookDTO.getId(), false));
            });
        }

        return bookDTOs;
    }

    private Specification<Book> buildTagSpecification(Long categoryId, Long mainDisplayId) {
        Specification<Book> tagSpec = null;

        if (categoryId != null) {
            tagSpec = BookSpecifications.hasCategory(categoryId);
        }

        if (mainDisplayId != null) {
            Specification<Book> mainDisplaySpec = BookSpecifications.hasMainDisplay(mainDisplayId);
            tagSpec = tagSpec != null ? tagSpec.or(mainDisplaySpec) : mainDisplaySpec;
        }

        return tagSpec;
    }

    /**
     * Get one book by id.
     *
     * @param id the id of the entity.
     * @return the entity.
     */
    @Transactional(readOnly = true)
    public Optional<BookDTO> findOne(Long id) {
        LOG.debug("Request to get Book : {}", id);
        return bookRepository.findWithAuthorAndTagsById(id).map(book -> {
            BookDTO bookDTO = bookMapper.toDto(book);

            // Add like count
            Long likeCount = likeRepository.countByBookId(id);
            bookDTO.setLikeCount(likeCount);

            // Check if current user liked this book (only if authenticated)
            SecurityUtils.getCurrentUserLogin().ifPresentOrElse(
                login -> {
                    Boolean isLiked = likeRepository.existsByBookIdAndCurrentUser(id);
                    bookDTO.setIsLikedByCurrentUser(isLiked);
                },
                () -> bookDTO.setIsLikedByCurrentUser(false) // Not authenticated = not liked
            );

            return bookDTO;
        });
    }

    /**
     * Soft delete the book by id (sets active = false, deletedAt and deletedBy).
     *
     * @param id the id of the entity.
     */
    public void delete(Long id) {
        LOG.debug("Request to soft delete Book : {}", id);
        bookRepository.findById(id).ifPresent(book -> {
            book.setActive(false);
            book.setDeletedAt(Instant.now());
            SecurityUtils.getCurrentUserLogin().ifPresent(book::setDeletedBy);
            book.setUpdatedAt(ZonedDateTime.now());
            bookRepository.save(book);
        });

        // Remove the book from all active packs; soft-delete any pack that falls below 2 books
        List<BookPack> affectedPacks = bookPackRepository.findActivePacksContainingBookEager(id);
        Instant now = Instant.now();
        String deletedBy = SecurityUtils.getCurrentUserLogin().orElse(null);
        for (BookPack pack : affectedPacks) {
            pack.getBooks().removeIf(b -> b.getId().equals(id));
            if (pack.getBooks().size() < 2) {
                pack.setActive(false);
                pack.setDeletedAt(now);
                if (deletedBy != null) {
                    pack.setDeletedBy(deletedBy);
                }
            }
            bookPackRepository.save(pack);
        }
    }

    /**
     * Hard delete the book by id (permanently removes from database).
     * WARNING: This cannot be undone and will affect order history.
     *
     * @param id the id of the entity.
     */
    public void deleteForever(Long id) {
        LOG.debug("Request to hard delete Book : {}", id);
        bookRepository.deleteById(id);
    }

    /**
     * Get all books liked by the current authenticated user.
     *
     * @param pageable the pagination information.
     * @return the list of liked books.
     */
    @Transactional(readOnly = true)
    public Page<BookDTO> findLikedBooksByCurrentUser(
        Pageable pageable
    ) {
        LOG.debug("Request to get books liked by current user");

        Specification<Book> spec = BookSpecifications.activeOnly().and(BookSpecifications.isLikedByCurrentUser());

        return bookRepository.findLikedBooksByCurrentUser(spec, pageable).map(bookMapper::toDto);
    }

    /**
     * Get suggestions for search terms.
     *
     * @param searchTerm the search term to get suggestions for.
     * @return the list of suggestions.
     */
    @Transactional(readOnly = true)
    public List<BookSuggestionDTO> getSuggestions(String searchTerm) {
        LOG.debug("Request to get suggestions for search term: {}", searchTerm);

        if (searchTerm == null || searchTerm.trim().isEmpty()) {
            return new ArrayList<>();
        }

        List<BookSuggestionDTO> suggestions = new ArrayList<>();
        String searchPattern = "%" + searchTerm.toLowerCase().trim() + "%";
        // Admin-defined synonym: also suggest what the target matches (same pattern when none)
        String targetPattern = searchSynonymService.resolve(searchTerm).map(t -> "%" + t + "%").orElse(searchPattern);

        // Get book title suggestions
        String titleQuery = """
            SELECT DISTINCT b.id, b.title
            FROM Book b
            WHERE LOWER(b.title) LIKE :searchPattern OR LOWER(b.title) LIKE :targetPattern
            ORDER BY b.title
            """;

        List<Object[]> titles = em.createQuery(titleQuery, Object[].class)
            .setParameter("searchPattern", searchPattern)
            .setParameter("targetPattern", targetPattern)
            .setMaxResults(MAX_SUGGESTIONS_PER_CATEGORY)
            .getResultList();

        titles.forEach(result -> suggestions.add(
            new BookSuggestionDTO((String) result[1], BookSuggestionDTO.SuggestionType.BOOK_TITLE, (Long) result[0])
        ));

        // Get author suggestions
        String authorQuery = """
            SELECT DISTINCT a.id, a.name
            FROM Author a
            WHERE LOWER(a.name) LIKE :searchPattern OR LOWER(a.name) LIKE :targetPattern
            ORDER BY a.name
            """;

        List<Object[]> authors = em.createQuery(authorQuery, Object[].class)
            .setParameter("searchPattern", searchPattern)
            .setParameter("targetPattern", targetPattern)
            .setMaxResults(MAX_SUGGESTIONS_PER_CATEGORY)
            .getResultList();

        authors.forEach(result -> suggestions.add(
            new BookSuggestionDTO((String) result[1], BookSuggestionDTO.SuggestionType.AUTHOR, (Long) result[0])
        ));

        // Get category suggestions (from tags)
        String categoryQuery = """
            SELECT DISTINCT t.id, t.nameEn
            FROM Tag t
            WHERE (LOWER(t.nameEn) LIKE :searchPattern OR LOWER(t.nameFr) LIKE :searchPattern
                OR LOWER(t.nameEn) LIKE :targetPattern OR LOWER(t.nameFr) LIKE :targetPattern)
            AND t.type = com.oussamabenberkane.espritlivre.domain.enumeration.TagType.CATEGORY
            ORDER BY t.nameEn
            """;

        List<Object[]> categories = em.createQuery(categoryQuery, Object[].class)
            .setParameter("searchPattern", searchPattern)
            .setParameter("targetPattern", targetPattern)
            .setMaxResults(MAX_SUGGESTIONS_PER_CATEGORY)
            .getResultList();

        categories.forEach(result -> suggestions.add(
            new BookSuggestionDTO((String) result[1], BookSuggestionDTO.SuggestionType.CATEGORY, (Long) result[0])
        ));

        return suggestions.stream()
            .distinct()
            .limit(MAX_TOTAL_SUGGESTIONS)
            .collect(Collectors.toList());
    }

    /**
     * Add tags to a book.
     *
     * @param bookId the book ID.
     * @param tagIds the list of tag IDs to add.
     * @return the updated book DTO.
     */
    public BookDTO addTagsToBook(Long bookId, List<Long> tagIds) {
        LOG.debug("Request to add tags {} to book {}", tagIds, bookId);

        Book book = bookRepository.findById(bookId)
            .orElseThrow(() -> new BadRequestAlertException("Book not found", "book", "idnotfound"));

        for (Long tagId : tagIds) {
            Tag tag = tagRepository.findById(tagId)
                .orElseThrow(() -> new BadRequestAlertException("Tag not found with id: " + tagId, "tag", "tagnotfound"));

            // Validate tag is active
            if (tag.getActive() == null || !tag.getActive()) {
                throw new BadRequestAlertException("Cannot assign inactive tag with id: " + tagId, "tag", "taginactive");
            }

            // Add tag to book if not already present
            book.addTag(tag);
        }

        book = bookRepository.save(book);
        return bookMapper.toDto(book);
    }

    /**
     * Remove tags from a book.
     *
     * @param bookId the book ID.
     * @param tagIds the list of tag IDs to remove.
     * @return the updated book DTO.
     */
    public BookDTO removeTagsFromBook(Long bookId, List<Long> tagIds) {
        LOG.debug("Request to remove tags {} from book {}", tagIds, bookId);

        Book book = bookRepository.findById(bookId)
            .orElseThrow(() -> new BadRequestAlertException("Book not found", "book", "idnotfound"));

        for (Long tagId : tagIds) {
            tagRepository.findById(tagId).ifPresent(book::removeTag);
        }

        book = bookRepository.save(book);
        return bookMapper.toDto(book);
    }

    /**
     * Find similar books using a weighted multi-signal scoring algorithm.
     * Signals: shared tags (+2 each, +3 for CATEGORY tags), same author (+5),
     * same language (+1), pack co-occurrence (+4 each), price proximity (+1),
     * recent popularity/trending (+1).
     *
     * @param bookId the source book ID.
     * @param size max number of results.
     * @return scored and ranked list of similar books.
     */
    @Transactional(readOnly = true)
    public List<BookDTO> findSimilarBooks(Long bookId, int size) {
        LOG.debug("Request to find similar books for Book : {}", bookId);

        Book sourceBook = bookRepository.findWithAuthorAndTagsById(bookId)
            .orElseThrow(() -> new BadRequestAlertException("Book not found", "book", "idnotfound"));

        Long authorId = sourceBook.getAuthor() != null ? sourceBook.getAuthor().getId() : -1L;
        String language = sourceBook.getLanguage() != null ? sourceBook.getLanguage().name() : "";
        BigDecimal sourcePrice = sourceBook.getPrice() != null ? sourceBook.getPrice() : BigDecimal.ZERO;

        // Collect category tag IDs for bonus scoring
        Set<Long> categoryTagIds = sourceBook.getTags().stream()
            .filter(t -> t.getType() != null && t.getType().name().equals("CATEGORY"))
            .map(Tag::getId)
            .collect(Collectors.toSet());

        // 1. Get candidates: books sharing tags or same author
        List<Object[]> candidates = bookRepository.findSimilarBookCandidates(bookId, authorId, language);

        if (candidates.isEmpty()) {
            return List.of();
        }

        // Build score map from tag/author/language signals
        Map<Long, Double> scoreMap = new HashMap<>();
        Map<Long, Integer> sharedTagCountMap = new HashMap<>();

        for (Object[] row : candidates) {
            Long candidateId = ((Number) row[0]).longValue();
            int sharedTags = ((Number) row[1]).intValue();
            boolean sameAuthor = ((Number) row[2]).intValue() == 1;
            boolean sameLanguage = ((Number) row[3]).intValue() == 1;

            double score = sharedTags * 2.0; // base tag score (+2 per shared tag)
            if (sameAuthor) score += 5.0;
            if (sameLanguage) score += 1.0;

            scoreMap.put(candidateId, score);
            sharedTagCountMap.put(candidateId, sharedTags);
        }

        List<Long> candidateIds = new ArrayList<>(scoreMap.keySet());

        // 2. Co-occurrence signal: books that appear together in packs
        List<Object[]> coOccurrences = bookRepository.findCoOccurringBooks(bookId);
        for (Object[] row : coOccurrences) {
            Long coBookId = ((Number) row[0]).longValue();
            int count = ((Number) row[1]).intValue();
            scoreMap.merge(coBookId, count * 4.0, Double::sum);
            if (!candidateIds.contains(coBookId)) {
                candidateIds.add(coBookId);
            }
        }

        // 3. Trending signal: recent likes in last 30 days
        if (!candidateIds.isEmpty()) {
            ZonedDateTime since = ZonedDateTime.now().minusDays(30);
            List<Object[]> recentLikes = likeRepository.countRecentLikesByBookIds(candidateIds, since);
            for (Object[] row : recentLikes) {
                Long likedBookId = ((Number) row[0]).longValue();
                long recentCount = ((Number) row[1]).longValue();
                if (recentCount > 0) {
                    scoreMap.merge(likedBookId, Math.min(recentCount, 3) * 1.0, Double::sum); // cap at +3
                }
            }
        }

        // 4. Price proximity: +1 if within 20% of source price
        // We'll apply this after fetching the full entities

        // 5. Rank by score, take top N * 2 to allow for price bonus reranking
        List<Long> topCandidateIds = candidateIds.stream()
            .sorted(Comparator.comparingDouble((Long id) -> scoreMap.getOrDefault(id, 0.0)).reversed())
            .limit((long) size * 2)
            .collect(Collectors.toList());

        if (topCandidateIds.isEmpty()) {
            return List.of();
        }

        // 6. Fetch full entities
        List<Book> books = bookRepository.findAllByIdsWithEagerRelationships(topCandidateIds);

        // 7. Apply price proximity bonus
        for (Book b : books) {
            if (b.getPrice() != null && sourcePrice.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal diff = b.getPrice().subtract(sourcePrice).abs();
                BigDecimal threshold = sourcePrice.multiply(new BigDecimal("0.20"));
                if (diff.compareTo(threshold) <= 0) {
                    scoreMap.merge(b.getId(), 1.0, Double::sum);
                }
            }
        }

        // 8. Final sort and convert to DTOs
        List<BookDTO> result = books.stream()
            .sorted(Comparator.comparingDouble((Book b) -> scoreMap.getOrDefault(b.getId(), 0.0)).reversed())
            .limit(size)
            .map(book -> {
                BookDTO dto = bookMapper.toDto(book);
                // Batch-set like counts
                Long likeCount = likeRepository.countByBookId(book.getId());
                dto.setLikeCount(likeCount);
                return dto;
            })
            .collect(Collectors.toList());

        // Set like status for current user
        if (!result.isEmpty()) {
            List<Long> resultIds = result.stream().map(BookDTO::getId).collect(Collectors.toList());
            SecurityUtils.getCurrentUserLogin().ifPresent(login -> {
                List<Long> likedIds = likeRepository.findBookIdsLikedByCurrentUser(resultIds);
                result.forEach(dto -> dto.setIsLikedByCurrentUser(likedIds.contains(dto.getId())));
            });
        }

        return result;
    }
}
