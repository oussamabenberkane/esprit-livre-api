package com.oussamabenberkane.espritlivre.service.dto.search;

import com.oussamabenberkane.espritlivre.domain.enumeration.SearchTermState;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Response shapes of the admin "Recherches" page.
 */
public final class SearchInsights {

    private SearchInsights() {}

    /**
     * @param deltaPct change vs previous window in % ({@code null} when there is no previous value);
     *                 for the success rate it is a difference in percentage points
     */
    public record Kpi(double value, Double previous, Double deltaPct, List<Double> sparkline) {}

    public record TodoCounts(long typos, long missing, long outOfStock) {}

    public record Overview(Kpi searches, Kpi successRatePct, Kpi unmet, Kpi newTerms, TodoCounts todo, List<InboxItem> topActions) {}

    public record InboxItem(
        String term,
        Diagnosis diagnosis,
        SearchTermState status,
        long count,
        long distinctSearchers,
        Instant lastSearchedAt,
        boolean isNew,
        boolean isReturning,
        CatalogMatch suggestion,
        List<Long> daily
    ) {}

    public record TrendPoint(LocalDate date, long count) {}

    public record TermDelta(String term, long current, long previous, Double deltaPct) {}

    public record Trends(List<TrendPoint> current, List<TrendPoint> previous, List<TermDelta> rising, List<TermDelta> falling, List<TermDelta> newTerms) {}

    /** @param dayOfWeek 1 = Monday … 7 = Sunday; hour 0–23, Africa/Algiers */
    public record HeatCell(int dayOfWeek, int hour, long count) {}

    public record BookBrief(Long id, String title, Integer stock, String coverUrl) {}

    public record DemandStockItem(String term, long count, List<BookBrief> books) {}

    public record DemandStock(List<DemandStockItem> outOfStock, List<DemandStockItem> invisible) {}

    public record TermRow(
        String term,
        long count,
        long distinctSearchers,
        double avgResults,
        long zeroCount,
        SearchTermState status,
        Instant lastSearchedAt
    ) {}

    public record VariantCount(String raw, long count) {}

    public record TermDetail(
        String term,
        List<TrendPoint> daily,
        List<VariantCount> variants,
        List<String> userLogins,
        long anonymousVisitors,
        SearchTermState status,
        String note,
        SearchSynonymDTO synonym,
        DiagnosisResult diagnosis,
        long count,
        long zeroCount
    ) {}

    public record Badge(long count) {}
}
