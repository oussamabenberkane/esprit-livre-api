package com.oussamabenberkane.espritlivre.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.oussamabenberkane.espritlivre.domain.SearchTermStatus;
import com.oussamabenberkane.espritlivre.domain.enumeration.SearchTermState;
import com.oussamabenberkane.espritlivre.repository.BookRepository;
import com.oussamabenberkane.espritlivre.repository.SearchLogRepository;
import com.oussamabenberkane.espritlivre.repository.SearchLogRepository.TermAggregateProjection;
import com.oussamabenberkane.espritlivre.repository.SearchTermStatusRepository;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.InboxItem;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.Overview;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.TermDelta;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;

/**
 * Ranking, status and export rules of the Recherches page. SQL aggregation is mocked:
 * Africa/Algiers day bucketing lives in SQL and is covered by {@link SearchPeriodTest} boundaries.
 */
@ExtendWith(MockitoExtension.class)
class SearchInsightsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Mock
    private SearchLogRepository logRepository;

    @Mock
    private SearchTermStatusRepository statusRepository;

    @Mock
    private SearchSynonymService synonymService;

    @Mock
    private SearchDiagnosisService diagnosisService;

    @Mock
    private BookRepository bookRepository;

    private SearchInsightsService service;

    @BeforeEach
    void setUp() {
        service = new SearchInsightsService(
            logRepository,
            statusRepository,
            synonymService,
            diagnosisService,
            bookRepository,
            Clock.fixed(NOW, ZoneOffset.UTC)
        );
        lenient().when(statusRepository.findAll()).thenReturn(List.of());
        lenient().when(diagnosisService.bestMatch(any())).thenReturn(Optional.empty());
        lenient().when(bookRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Pageable.class)))
            .thenReturn(Page.empty());
    }

    private static TermAggregateProjection agg(String term, long count, long zero, Instant last, Instant lastZero) {
        return new TermAggregateProjection() {
            public String getTerm() { return term; }
            public Number getSearchCount() { return count; }
            public Number getDistinctSearchers() { return count; }
            public Number getAvgResults() { return zero == count ? 0.0 : 3.0; }
            public Number getZeroCount() { return zero; }
            public Number getLastSearchedAtMs() { return last.toEpochMilli(); }
            public Number getLastZeroAtMs() { return lastZero == null ? null : lastZero.toEpochMilli(); }
            public Boolean getHasLoggedIn() { return false; }
        };
    }

    @Test
    void overview_emptyPeriod_returnsZeros() {
        when(logRepository.findTermAggregates(any(), any())).thenReturn(List.of());

        Overview o = service.overview(30);

        assertThat(o.searches().value()).isZero();
        assertThat(o.searches().deltaPct()).isNull();
        assertThat(o.successRatePct().value()).isEqualTo(100.0);
        assertThat(o.unmet().value()).isZero();
        assertThat(o.topActions()).isEmpty();
        assertThat(o.todo().typos()).isZero();
        assertThat(o.searches().sparkline()).hasSize(30).containsOnly(0.0);
    }

    @Test
    void inbox_handledTermSearchedAgain_isReturning() {
        Instant handledAt = NOW.minusSeconds(7200);
        Instant failedAgain = NOW.minusSeconds(600);
        when(logRepository.findTermAggregates(any(), any())).thenReturn(List.of(agg("l'étranger camus", 8, 8, failedAgain, failedAgain)));
        SearchTermStatus handled = new SearchTermStatus("l'étranger camus");
        handled.setStatus(SearchTermState.HANDLED);
        handled.setHandledAt(handledAt);
        when(statusRepository.findAll()).thenReturn(List.of(handled));

        List<InboxItem> inbox = service.inbox(30, SearchTermState.NEW);

        assertThat(inbox).hasSize(1);
        assertThat(inbox.get(0).isReturning()).isTrue();
        assertThat(inbox.get(0).status()).isEqualTo(SearchTermState.NEW);
    }

    @Test
    void inbox_answeredSinceThen_isNotListed() {
        Instant failed = NOW.minusSeconds(7200);
        Instant answered = NOW.minusSeconds(600);
        when(logRepository.findTermAggregates(any(), any())).thenReturn(List.of(agg("camus", 5, 2, answered, failed)));

        assertThat(service.inbox(30, SearchTermState.NEW)).isEmpty();
    }

    @Test
    void rising_ignoresTermsBelowMinCount() {
        List<TermDelta> deltas = List.of(
            new TermDelta("petit", 2, 1, 100.0),
            new TermDelta("camus", 10, 4, 150.0),
            new TermDelta("hugo", 5, 4, 25.0)
        );

        assertThat(SearchInsightsService.rising(deltas)).extracting(TermDelta::term).containsExactly("camus", "hugo");
    }

    @Test
    void csv_hasBomAndSemicolonHeader() {
        when(logRepository.findTermAggregates(any(), any())).thenReturn(List.of(agg("tolstoï; guerre", 3, 0, NOW, null)));

        String csv = service.exportCsv(30, null, null, null, false);

        assertThat(csv).startsWith("﻿Terme;Recherches;Personnes;Résultats moyens;Statut;Dernière recherche\n");
        assertThat(csv).contains("\"tolstoï; guerre\";3;3;3,0;À traiter;2026-12-07 11:00");
    }
}
