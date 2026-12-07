package com.oussamabenberkane.espritlivre.service;

import com.oussamabenberkane.espritlivre.domain.SearchSynonym;
import com.oussamabenberkane.espritlivre.domain.SearchTermStatus;
import com.oussamabenberkane.espritlivre.domain.enumeration.SearchTermState;
import com.oussamabenberkane.espritlivre.repository.SearchSynonymRepository;
import com.oussamabenberkane.espritlivre.repository.SearchTermStatusRepository;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchSynonymDTO;
import com.oussamabenberkane.espritlivre.web.rest.errors.BadRequestAlertException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

/**
 * Admin-defined search synonyms ("agata christi" → "agatha christie").
 * The public book search reads them through {@link #resolve(String)}, served from an in-memory
 * copy of the (small) table that is reloaded whenever a synonym is created or deleted.
 * Synonyms never chain: a target cannot itself be a synonym term, and a term cannot be a target.
 */
@Service
@Transactional
public class SearchSynonymService {

    private static final String ENTITY_NAME = "searchSynonym";
    private static final int MAX_LENGTH = 255;

    private final SearchSynonymRepository synonymRepository;
    private final SearchTermStatusRepository statusRepository;
    private final Clock clock;

    /** Other API instances pick up synonym changes within this delay. */
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    /** term → target, both normalized, and when it expires. {@code null} until first use or after a change. */
    private volatile CachedSynonyms cache;

    private record CachedSynonyms(Map<String, String> byTerm, Instant expiresAt) {}

    @Autowired // two constructors (the other takes a Clock, for tests): tell Spring which one to use
    public SearchSynonymService(SearchSynonymRepository synonymRepository, SearchTermStatusRepository statusRepository) {
        this(synonymRepository, statusRepository, Clock.systemUTC());
    }

    SearchSynonymService(SearchSynonymRepository synonymRepository, SearchTermStatusRepository statusRepository, Clock clock) {
        this.synonymRepository = synonymRepository;
        this.statusRepository = statusRepository;
        this.clock = clock;
    }

    /** The synonym target of a typed term, if the admin defined one. */
    @Transactional(readOnly = true)
    public Optional<String> resolve(String rawTerm) {
        if (!StringUtils.hasText(rawTerm)) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache().get(SearchLogService.normalize(rawTerm)));
    }

    public SearchSynonymDTO create(String rawTerm, String rawTarget, String login) {
        if (!StringUtils.hasText(rawTerm) || !StringUtils.hasText(rawTarget)) {
            throw new BadRequestAlertException("Term and target are required", ENTITY_NAME, "synonymempty");
        }
        String term = truncate(SearchLogService.normalize(rawTerm));
        String target = truncate(SearchLogService.normalize(rawTarget));
        if (term.equals(target) || synonymRepository.existsByTerm(target) || synonymRepository.existsByTarget(term)) {
            throw new BadRequestAlertException("A synonym cannot point to itself or chain", ENTITY_NAME, "synonymselforchain");
        }
        if (synonymRepository.existsByTerm(term)) {
            throw new BadRequestAlertException("This term already has a synonym", ENTITY_NAME, "synonymexists");
        }
        Instant now = clock.instant();
        SearchSynonym saved = synonymRepository.save(new SearchSynonym(term, target, now, login));

        // A synonym answers the search: the term leaves the inbox.
        SearchTermStatus status = statusRepository.findById(term).orElseGet(() -> new SearchTermStatus(term));
        status.setStatus(SearchTermState.HANDLED);
        status.setHandledAt(now);
        status.setUpdatedAt(now);
        status.setUpdatedBy(login);
        statusRepository.save(status);

        invalidate();
        return SearchSynonymDTO.of(saved);
    }

    public void delete(Long id) {
        synonymRepository.deleteById(id);
        invalidate();
    }

    @Transactional(readOnly = true)
    public List<SearchSynonymDTO> findAll() {
        return synonymRepository.findAll().stream().map(SearchSynonymDTO::of).toList();
    }

    @Transactional(readOnly = true)
    public Optional<SearchSynonymDTO> findByTerm(String rawTerm) {
        return synonymRepository.findByTerm(SearchLogService.normalize(rawTerm)).map(SearchSynonymDTO::of);
    }

    private Map<String, String> cache() {
        CachedSynonyms current = cache;
        Instant now = clock.instant();
        if (current == null || !current.expiresAt().isAfter(now)) {
            Map<String, String> byTerm = synonymRepository
                .findAll()
                .stream()
                .collect(Collectors.toUnmodifiableMap(SearchSynonym::getTerm, SearchSynonym::getTarget, (a, b) -> a));
            current = new CachedSynonyms(byTerm, now.plus(CACHE_TTL));
            cache = current;
        }
        return current.byTerm();
    }

    /**
     * Drop the cache once the change is committed: clearing it earlier would let a concurrent search
     * reload the old table and keep it.
     */
    private void invalidate() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        cache = null;
                    }
                }
            );
        } else {
            cache = null;
        }
    }

    private static String truncate(String value) {
        return value.length() <= MAX_LENGTH ? value : value.substring(0, MAX_LENGTH);
    }
}
