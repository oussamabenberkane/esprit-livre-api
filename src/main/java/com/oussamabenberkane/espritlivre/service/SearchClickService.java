package com.oussamabenberkane.espritlivre.service;

import com.oussamabenberkane.espritlivre.domain.SearchClick;
import com.oussamabenberkane.espritlivre.repository.SearchClickRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Records clicks on search results. Fire-and-forget: never throws, never slows the storefront.
 */
@Service
public class SearchClickService {

    private static final Logger LOG = LoggerFactory.getLogger(SearchClickService.class);

    private final SearchClickRepository searchClickRepository;

    public SearchClickService(SearchClickRepository searchClickRepository) {
        this.searchClickRepository = searchClickRepository;
    }

    /** Caller resolves the login beforehand: the security context does not reach the async executor. */
    @Async
    @Transactional
    public void record(String rawTerm, Long bookId, Long packId, Integer position, String visitorId, String userLogin) {
        try {
            if (!StringUtils.hasText(rawTerm) || (bookId == null && packId == null)) {
                return;
            }
            String term = truncate(SearchLogService.normalize(rawTerm), 255);
            String visitor = StringUtils.hasText(visitorId) ? truncate(visitorId.trim(), 64) : null;
            Integer safePosition = position != null && position >= 0 && position < 10_000 ? position : null;
            searchClickRepository.save(new SearchClick(term, bookId, packId, safePosition, visitor, userLogin, Instant.now()));
        } catch (Exception e) {
            LOG.warn("Failed to persist search click for term '{}'", rawTerm, e);
        }
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
