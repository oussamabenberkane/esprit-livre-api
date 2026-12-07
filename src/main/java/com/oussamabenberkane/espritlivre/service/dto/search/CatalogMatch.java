package com.oussamabenberkane.espritlivre.service.dto.search;

/**
 * Closest catalogue entry to a search term.
 *
 * @param label      book title or author name
 * @param kind       "BOOK" or "AUTHOR"
 * @param similarity pg_trgm word_similarity in [0, 1]
 * @param bookCount  books behind this entry (1 for a title, the author's books for an author)
 */
public record CatalogMatch(String label, String kind, double similarity, long bookCount) {}
