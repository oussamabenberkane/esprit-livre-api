package com.oussamabenberkane.espritlivre.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.oussamabenberkane.espritlivre.service.dto.search.CatalogMatch;
import com.oussamabenberkane.espritlivre.service.dto.search.Diagnosis;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Pure classification rules of zero-result searches (the trigram query itself needs PostgreSQL).
 */
class SearchDiagnosisServiceTest {

    private static Optional<CatalogMatch> match(double similarity) {
        return Optional.of(new CatalogMatch("Agatha Christie", "AUTHOR", similarity, 12));
    }

    @Test
    void classify_closeMatch_isTypo() {
        assertThat(SearchDiagnosisService.classify("agata christi", 12, 5, match(0.62))).isEqualTo(Diagnosis.TYPO);
    }

    @Test
    void classify_shortTerm_isNoise() {
        assertThat(SearchDiagnosisService.classify("ab", 9, 9, Optional.empty())).isEqualTo(Diagnosis.NOISE);
    }

    @Test
    void classify_digitsOnly_isNoise() {
        assertThat(SearchDiagnosisService.classify("1234", 9, 9, Optional.empty())).isEqualTo(Diagnosis.NOISE);
    }

    @Test
    void classify_singleSearchNoMatch_isNoise() {
        assertThat(SearchDiagnosisService.classify("zzqx livre", 1, 1, Optional.empty())).isEqualTo(Diagnosis.NOISE);
    }

    @Test
    void classify_repeatedNoMatch_isMissing() {
        assertThat(SearchDiagnosisService.classify("l'étranger camus", 8, 6, match(0.3))).isEqualTo(Diagnosis.MISSING);
    }

    @Test
    void classify_arabicTermWithoutMatch_isMissing() {
        assertThat(SearchDiagnosisService.classify("أجاثا كريستي", 4, 3, Optional.empty())).isEqualTo(Diagnosis.MISSING);
    }
}
