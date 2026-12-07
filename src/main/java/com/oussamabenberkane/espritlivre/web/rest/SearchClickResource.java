package com.oussamabenberkane.espritlivre.web.rest;

import com.oussamabenberkane.espritlivre.security.SecurityUtils;
import com.oussamabenberkane.espritlivre.service.SearchClickService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public, fire-and-forget: the storefront reports which result a visitor opened after a search.
 * Always answers 204 so a tracking problem can never surface to the visitor.
 */
@RestController
@RequestMapping("/api/search-clicks")
public class SearchClickResource {

    public record SearchClickRequest(String term, Long bookId, Long packId, Integer position) {}

    private static final Logger LOG = LoggerFactory.getLogger(SearchClickResource.class);

    private final SearchClickService searchClickService;

    public SearchClickResource(SearchClickService searchClickService) {
        this.searchClickService = searchClickService;
    }

    @PostMapping("")
    public ResponseEntity<Void> record(
        @RequestBody(required = false) SearchClickRequest request,
        @RequestHeader(value = "X-Visitor-Id", required = false) String visitorId
    ) {
        if (request != null) {
            try {
                String userLogin = SecurityUtils.isAuthenticated() ? SecurityUtils.getCurrentUserLogin().orElse(null) : null;
                searchClickService.record(request.term(), request.bookId(), request.packId(), request.position(), visitorId, userLogin);
            } catch (RuntimeException e) {
                // e.g. TaskRejectedException when the async executor is saturated: drop the click, never fail the visitor
                LOG.debug("Search click dropped: {}", e.getMessage());
            }
        }
        return ResponseEntity.noContent().build();
    }
}
