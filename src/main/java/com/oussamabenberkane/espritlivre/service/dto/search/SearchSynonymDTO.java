package com.oussamabenberkane.espritlivre.service.dto.search;

import com.oussamabenberkane.espritlivre.domain.SearchSynonym;
import java.time.Instant;

public record SearchSynonymDTO(Long id, String term, String target, Instant createdAt) {
    public static SearchSynonymDTO of(SearchSynonym s) {
        return new SearchSynonymDTO(s.getId(), s.getTerm(), s.getTarget(), s.getCreatedAt());
    }
}
