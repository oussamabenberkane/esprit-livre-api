package com.oussamabenberkane.espritlivre.service.specs;

import com.oussamabenberkane.espritlivre.domain.Author;
import com.oussamabenberkane.espritlivre.domain.Book;
import com.oussamabenberkane.espritlivre.domain.Tag;
import com.oussamabenberkane.espritlivre.domain.enumeration.BookStatus;
import com.oussamabenberkane.espritlivre.domain.enumeration.Language;
import com.oussamabenberkane.espritlivre.domain.enumeration.TagType;
import com.oussamabenberkane.espritlivre.service.util.TextNormalizationUtils;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public class BookSpecifications {

    /**
     * Specification to filter only active (non-soft-deleted) books.
     * This should be composed with all queries to exclude soft-deleted entities.
     */
    public static Specification<Book> activeOnly() {
        return (root, query, builder) -> builder.equal(root.get("active"), true);
    }

    public static Specification<Book> hasAuthor(List<Long> authorIds) {
        return (root, query, builder) -> {
            if (authorIds == null || authorIds.isEmpty()) {
                return builder.conjunction();
            }
            Join<Book, Author> authorJoin = root.join("author", JoinType.INNER);
            return authorJoin.get("id").in(authorIds);
        };
    }

    public static Specification<Book> hasPriceBetween(BigDecimal minPrice, BigDecimal maxPrice) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (minPrice != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("price"), minPrice));
            }

            if (maxPrice != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("price"), maxPrice));
            }

            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    public static Specification<Book> hasTagOfType(TagType tagType, Long tagId) {
        return (root, query, builder) -> {
            if (tagId == null) {
                return builder.conjunction();
            }

            // Add distinct to avoid duplicates when joining
            query.distinct(true);

            Join<Book, Tag> tagJoin = root.join("tags", JoinType.INNER);
            return builder.and(
                builder.equal(tagJoin.get("type"), tagType),
                builder.equal(tagJoin.get("id"), tagId)
            );
        };
    }

    public static Specification<Book> hasCategory(Long categoryId) {
        return hasTagOfType(TagType.CATEGORY, categoryId);
    }

    public static Specification<Book> hasMainDisplay(Long mainDisplayId) {
        return hasTagOfType(TagType.MAIN_DISPLAY, mainDisplayId);
    }

    /**
     * Search books by text with accent-insensitive matching.
     * Uses PostgreSQL unaccent() function for database-level accent normalization.
     * Searches in: title, author name, tag names (EN and FR).
     *
     * @param searchTerm the search term
     * @return the specification
     */
    public static Specification<Book> searchByText(String searchTerm) {
        return searchByText(searchTerm, Optional.empty());
    }

    /**
     * Text search that also matches an admin-defined synonym target: a book matches when it
     * matches the typed term OR the synonym target (e.g. "agata christi" → "agatha christie").
     *
     * @param searchTerm    the term typed by the visitor
     * @param synonymTarget the synonym target for this term, if any
     * @return the specification
     */
    public static Specification<Book> searchByText(String searchTerm, Optional<String> synonymTarget) {
        return (root, query, builder) -> {
            String termPattern = toSearchPattern(searchTerm);
            String targetPattern = synonymTarget.map(BookSpecifications::toSearchPattern).orElse(null);
            if (termPattern == null && targetPattern == null) {
                return builder.conjunction();
            }
            query.distinct(true);

            // unaccent(lower(field)) expressions: accent-insensitive matching
            Expression<String> titleUnaccent = builder.function("unaccent", String.class, builder.lower(root.get("title")));
            Join<Book, Author> authorJoin = root.join("author", JoinType.LEFT);
            Expression<String> authorUnaccent = builder.function("unaccent", String.class, builder.lower(authorJoin.get("name")));
            Join<Book, Tag> tagJoin = root.join("tags", JoinType.LEFT);
            Expression<String> tagNameEnUnaccent = builder.function("unaccent", String.class, builder.lower(tagJoin.get("nameEn")));
            Expression<String> tagNameFrUnaccent = builder.function("unaccent", String.class, builder.lower(tagJoin.get("nameFr")));

            List<Predicate> matches = new ArrayList<>();
            for (String pattern : new String[] { termPattern, targetPattern }) {
                if (pattern == null) {
                    continue;
                }
                matches.add(builder.like(titleUnaccent, pattern));
                matches.add(builder.like(authorUnaccent, pattern));
                matches.add(builder.like(tagNameEnUnaccent, pattern));
                matches.add(builder.like(tagNameFrUnaccent, pattern));
            }
            return builder.or(matches.toArray(new Predicate[0]));
        };
    }

    /**
     * Normalize a term (accents, case, trailing book-format descriptors such as "-broché")
     * into a LIKE pattern, or {@code null} when nothing searchable is left.
     */
    private static String toSearchPattern(String term) {
        if (term == null || term.trim().isEmpty()) {
            return null;
        }
        String normalized = TextNormalizationUtils.stripBookFormatKeywords(TextNormalizationUtils.normalizeForSearch(term));
        return normalized.isEmpty() ? null : "%" + normalized + "%";
    }

    public static Specification<Book> isLikedByCurrentUser() {
        return (root, query, builder) -> {
            query.distinct(true);
            return builder.isNotNull(root.get("id"));
        };
    }

    public static Specification<Book> hasLanguage(List<String> languages) {
        return (root, query, builder) -> {
            if (languages == null || languages.isEmpty()) {
                return builder.conjunction();
            }

            // Convert string list to Language enum list
            List<Language> languageEnums = languages.stream()
                .map(lang -> {
                    try {
                        return Language.valueOf(lang.toUpperCase());
                    } catch (IllegalArgumentException e) {
                        return null;
                    }
                })
                .filter(lang -> lang != null)
                .collect(Collectors.toList());

            if (languageEnums.isEmpty()) {
                return builder.conjunction();
            }

            return root.get("language").in(languageEnums);
        };
    }

    public static Specification<Book> isOnSale() {
        return (root, query, builder) -> builder.equal(root.get("onSale"), true);
    }

    public static Specification<Book> isVisibleInCatalog(Boolean visibleInCatalog) {
        return (root, query, builder) -> {
            if (visibleInCatalog == null) {
                return builder.conjunction();
            }
            return builder.equal(root.get("visibleInCatalog"), visibleInCatalog);
        };
    }

    /**
     * Specification to filter books by stock status.
     * AVAILABLE: stockQuantity >= 1
     * OUT_OF_STOCK: stockQuantity is null or stockQuantity = 0
     */
    public static Specification<Book> hasStatus(BookStatus status) {
        return (root, query, builder) -> {
            if (status == null) {
                return builder.conjunction();
            }

            if (status == BookStatus.AVAILABLE) {
                return builder.greaterThanOrEqualTo(root.get("stockQuantity"), 1);
            } else {
                // OUT_OF_STOCK: stockQuantity is null or 0
                return builder.or(
                    builder.isNull(root.get("stockQuantity")),
                    builder.equal(root.get("stockQuantity"), 0)
                );
            }
        };
    }
}
