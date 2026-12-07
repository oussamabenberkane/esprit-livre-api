package com.oussamabenberkane.espritlivre.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.oussamabenberkane.espritlivre.domain.SearchSynonym;
import com.oussamabenberkane.espritlivre.domain.SearchTermStatus;
import com.oussamabenberkane.espritlivre.domain.enumeration.SearchTermState;
import com.oussamabenberkane.espritlivre.repository.SearchSynonymRepository;
import com.oussamabenberkane.espritlivre.repository.SearchTermStatusRepository;
import com.oussamabenberkane.espritlivre.web.rest.errors.BadRequestAlertException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Synonym resolution, anti-chaining rules and cache invalidation. Pure Mockito.
 */
@ExtendWith(MockitoExtension.class)
class SearchSynonymServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Mock
    private SearchSynonymRepository synonymRepository;

    @Mock
    private SearchTermStatusRepository statusRepository;

    private SearchSynonymService service;

    @BeforeEach
    void setUp() {
        service = new SearchSynonymService(synonymRepository, statusRepository, Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(synonymRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(statusRepository.findById(anyString())).thenReturn(Optional.empty());
    }

    @Test
    void resolve_knownTerm_returnsTarget() {
        when(synonymRepository.findAll()).thenReturn(List.of(new SearchSynonym("agata christi", "agatha christie", NOW, "admin")));

        assertThat(service.resolve("  Agata  Christi ")).contains("agatha christie");
    }

    @Test
    void resolve_unknownTerm_empty() {
        when(synonymRepository.findAll()).thenReturn(List.of(new SearchSynonym("agata christi", "agatha christie", NOW, "admin")));

        assertThat(service.resolve("camus")).isEmpty();
        assertThat(service.resolve("   ")).isEmpty();
    }

    @Test
    void synonym_selfOrChain_rejectedOrNotChained() {
        // a → a (after normalization)
        assertThatThrownBy(() -> service.create("camus", "  Camus ", "admin")).isInstanceOf(BadRequestAlertException.class);

        // existing a → b : b → c would chain (b is already a target)
        when(synonymRepository.existsByTarget("b")).thenReturn(true);
        assertThatThrownBy(() -> service.create("b", "c", "admin")).isInstanceOf(BadRequestAlertException.class);

        // existing a → b : x → a would chain (a is already a term)
        when(synonymRepository.existsByTerm("a")).thenReturn(true);
        assertThatThrownBy(() -> service.create("x", "a", "admin")).isInstanceOf(BadRequestAlertException.class);
    }

    @Test
    void create_invalidatesCache() {
        when(synonymRepository.findAll()).thenReturn(List.of());
        assertThat(service.resolve("agata christi")).isEmpty();

        service.create("Agata Christi", "Agatha Christie", "admin");

        when(synonymRepository.findAll()).thenReturn(List.of(new SearchSynonym("agata christi", "agatha christie", NOW, "admin")));
        assertThat(service.resolve("agata christi")).contains("agatha christie");
    }

    @Test
    void create_marksTermHandled() {
        service.create("Agata Christi", "Agatha Christie", "admin");

        ArgumentCaptor<SearchTermStatus> captor = ArgumentCaptor.forClass(SearchTermStatus.class);
        Mockito.verify(statusRepository).save(captor.capture());
        assertThat(captor.getValue().getNormalizedTerm()).isEqualTo("agata christi");
        assertThat(captor.getValue().getStatus()).isEqualTo(SearchTermState.HANDLED);
        assertThat(captor.getValue().getHandledAt()).isEqualTo(NOW);
    }
}
