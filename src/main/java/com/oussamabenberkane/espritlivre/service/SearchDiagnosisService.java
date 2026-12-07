package com.oussamabenberkane.espritlivre.service;

import com.oussamabenberkane.espritlivre.repository.SearchLogRepository;
import com.oussamabenberkane.espritlivre.service.dto.search.CatalogMatch;
import com.oussamabenberkane.espritlivre.service.dto.search.Diagnosis;
import com.oussamabenberkane.espritlivre.service.dto.search.DiagnosisResult;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Classifies zero-result searches so the admin knows what to do with each one:
 * a misspelling of something we sell (add a synonym), a book we don't sell (stock it), or noise (ignore).
 */
@Service
@Transactional(readOnly = true)
public class SearchDiagnosisService {

    /** word_similarity from which a catalogue entry is taken as the intended term. */
    static final double TYPO_MIN_SIMILARITY = 0.5;
    /** Shorter terms carry no intent we can act on. */
    static final int NOISE_MIN_LENGTH = 3;

    private final SearchLogRepository searchLogRepository;

    public SearchDiagnosisService(SearchLogRepository searchLogRepository) {
        this.searchLogRepository = searchLogRepository;
    }

    public DiagnosisResult diagnose(String term, long searchCount, long distinctSearchers) {
        Optional<CatalogMatch> best = bestMatch(term);
        Diagnosis diagnosis = classify(term, searchCount, distinctSearchers, best);
        return new DiagnosisResult(diagnosis, diagnosis == Diagnosis.TYPO ? best.orElse(null) : null);
    }

    public Optional<CatalogMatch> bestMatch(String term) {
        if (term == null || term.isBlank()) {
            return Optional.empty();
        }
        return searchLogRepository
            .findBestCatalogMatch(term)
            .stream()
            .findFirst()
            .map(p ->
                new CatalogMatch(
                    p.getLabel(),
                    p.getKind(),
                    p.getSim() == null ? 0.0 : p.getSim().doubleValue(),
                    p.getBookCount() == null ? 0L : p.getBookCount().longValue()
                )
            );
    }

    /**
     * Pure classification, in order: close catalogue match → TYPO; too short or no letter → NOISE;
     * a single search by a single person → NOISE; otherwise → MISSING.
     */
    static Diagnosis classify(String term, long searchCount, long distinctSearchers, Optional<CatalogMatch> best) {
        if (best.isPresent() && best.get().similarity() >= TYPO_MIN_SIMILARITY) {
            return Diagnosis.TYPO;
        }
        String stripped = term == null ? "" : term.strip();
        if (stripped.length() < NOISE_MIN_LENGTH || stripped.chars().noneMatch(Character::isLetter)) {
            return Diagnosis.NOISE;
        }
        if (searchCount <= 1 && distinctSearchers <= 1) {
            return Diagnosis.NOISE;
        }
        return Diagnosis.MISSING;
    }
}
