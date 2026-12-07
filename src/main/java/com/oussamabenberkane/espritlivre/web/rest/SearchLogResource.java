package com.oussamabenberkane.espritlivre.web.rest;

import com.oussamabenberkane.espritlivre.domain.enumeration.SearchTermState;
import com.oussamabenberkane.espritlivre.security.SecurityUtils;
import com.oussamabenberkane.espritlivre.service.SearchInsightsService;
import com.oussamabenberkane.espritlivre.service.SearchLogService;
import com.oussamabenberkane.espritlivre.service.SearchPeriod;
import com.oussamabenberkane.espritlivre.service.SearchSynonymService;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchSynonymDTO;
import com.oussamabenberkane.espritlivre.service.dto.SearchLogDTO;
import com.oussamabenberkane.espritlivre.service.dto.SearchLogStatsDTO;
import com.oussamabenberkane.espritlivre.service.dto.SearchTermStatDTO;
import com.oussamabenberkane.espritlivre.service.dto.SearchTrendPointDTO;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Search analytics for the admin dashboard.
 * Admin-only: /api/admin/** is restricted to ROLE_ADMIN by SecurityConfiguration.
 */
@RestController
@RequestMapping("/api/admin/search-logs")
@Validated
public class SearchLogResource {

    private final SearchLogService searchLogService;
    private final SearchInsightsService insightsService;
    private final SearchSynonymService synonymService;

    public SearchLogResource(SearchLogService searchLogService, SearchInsightsService insightsService, SearchSynonymService synonymService) {
        this.searchLogService = searchLogService;
        this.insightsService = insightsService;
        this.synonymService = synonymService;
    }

    /** The term travels in the body: it may contain '/', '?', '#'. */
    public record TermStatusRequest(String term, SearchTermState status, String note) {}

    public record SynonymRequest(String term, String target) {}

    @GetMapping("/stats")
    public ResponseEntity<SearchLogStatsDTO> getStats(
        @RequestParam(value = "days", defaultValue = "30") @Min(1) @Max(365) int days
    ) {
        return ResponseEntity.ok(searchLogService.getStats(days));
    }

    @GetMapping("/top-terms")
    public ResponseEntity<List<SearchTermStatDTO>> getTopTerms(
        @RequestParam(value = "days", defaultValue = "30") @Min(1) @Max(365) int days,
        @RequestParam(value = "limit", defaultValue = "20") @Min(1) @Max(100) int limit
    ) {
        return ResponseEntity.ok(searchLogService.getTopTerms(days, limit));
    }

    @GetMapping("/zero-results")
    public ResponseEntity<List<SearchTermStatDTO>> getZeroResultTerms(
        @RequestParam(value = "days", defaultValue = "30") @Min(1) @Max(365) int days,
        @RequestParam(value = "limit", defaultValue = "20") @Min(1) @Max(100) int limit
    ) {
        return ResponseEntity.ok(searchLogService.getTopZeroResultTerms(days, limit));
    }

    @GetMapping("/trend")
    public ResponseEntity<List<SearchTrendPointDTO>> getTrend(
        @RequestParam(value = "days", defaultValue = "30") @Min(1) @Max(365) int days
    ) {
        return ResponseEntity.ok(searchLogService.getDailyTrend(days));
    }

    @GetMapping("")
    public ResponseEntity<Page<SearchLogDTO>> getRecentSearches(@ParameterObject Pageable pageable) {
        return ResponseEntity.ok(searchLogService.getRecentSearches(pageable));
    }

    // ---- Recherches page (lot 1). days = 0 means "today" (Africa/Algiers).

    @GetMapping("/overview")
    public ResponseEntity<SearchInsights.Overview> getOverview(@RequestParam(defaultValue = "30") @Min(0) @Max(365) int days) {
        return ResponseEntity.ok(insightsService.overview(days));
    }

    @GetMapping("/inbox")
    public ResponseEntity<List<SearchInsights.InboxItem>> getInbox(
        @RequestParam(defaultValue = "30") @Min(0) @Max(365) int days,
        @RequestParam(required = false) SearchTermState status
    ) {
        return ResponseEntity.ok(insightsService.inbox(days, status));
    }

    @PutMapping("/terms/status")
    public ResponseEntity<Void> updateTermStatus(@RequestBody TermStatusRequest request) {
        insightsService.updateStatus(request.term(), request.status(), request.note(), SecurityUtils.getCurrentUserLogin().orElse(null));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/synonyms")
    public ResponseEntity<List<SearchSynonymDTO>> getSynonyms() {
        return ResponseEntity.ok(synonymService.findAll());
    }

    @PostMapping("/synonyms")
    public ResponseEntity<SearchSynonymDTO> createSynonym(@RequestBody SynonymRequest request) {
        return ResponseEntity.ok(synonymService.create(request.term(), request.target(), SecurityUtils.getCurrentUserLogin().orElse(null)));
    }

    @DeleteMapping("/synonyms/{id}")
    public ResponseEntity<Void> deleteSynonym(@PathVariable Long id) {
        synonymService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/trends")
    public ResponseEntity<SearchInsights.Trends> getTrends(@RequestParam(defaultValue = "30") @Min(0) @Max(365) int days) {
        return ResponseEntity.ok(insightsService.trends(days));
    }

    @GetMapping("/heatmap")
    public ResponseEntity<List<SearchInsights.HeatCell>> getHeatmap(@RequestParam(defaultValue = "30") @Min(0) @Max(365) int days) {
        return ResponseEntity.ok(insightsService.heatmap(days));
    }

    @GetMapping("/demand-stock")
    public ResponseEntity<SearchInsights.DemandStock> getDemandStock(@RequestParam(defaultValue = "30") @Min(0) @Max(365) int days) {
        return ResponseEntity.ok(insightsService.demandStock(days));
    }

    @GetMapping("/terms")
    public ResponseEntity<Page<SearchInsights.TermRow>> getTerms(
        @RequestParam(defaultValue = "30") @Min(0) @Max(365) int days,
        @RequestParam(required = false) String q,
        @RequestParam(required = false) String results,
        @RequestParam(required = false) SearchTermState status,
        @RequestParam(defaultValue = "false") boolean loggedIn,
        @ParameterObject Pageable pageable
    ) {
        return ResponseEntity.ok(insightsService.terms(days, q, results, status, loggedIn, pageable));
    }

    @GetMapping("/term")
    public ResponseEntity<SearchInsights.TermDetail> getTerm(
        @RequestParam String term,
        @RequestParam(defaultValue = "30") @Min(0) @Max(365) int days
    ) {
        return ResponseEntity.ok(insightsService.term(term, days));
    }

    @GetMapping(value = "/export.csv")
    public ResponseEntity<byte[]> exportCsv(
        @RequestParam(defaultValue = "30") @Min(0) @Max(365) int days,
        @RequestParam(required = false) String q,
        @RequestParam(required = false) String results,
        @RequestParam(required = false) SearchTermState status,
        @RequestParam(defaultValue = "false") boolean loggedIn
    ) {
        byte[] body = insightsService.exportCsv(days, q, results, status, loggedIn).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"recherches-" + LocalDate.now(SearchPeriod.ZONE) + ".csv\"")
            .body(body);
    }

    @GetMapping("/badge")
    public ResponseEntity<SearchInsights.Badge> getBadge() {
        return ResponseEntity.ok(insightsService.badge());
    }
}
