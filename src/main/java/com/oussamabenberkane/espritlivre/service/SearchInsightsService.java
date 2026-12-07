package com.oussamabenberkane.espritlivre.service;

import com.oussamabenberkane.espritlivre.domain.Book;
import com.oussamabenberkane.espritlivre.domain.SearchTermStatus;
import com.oussamabenberkane.espritlivre.domain.enumeration.SearchTermState;
import com.oussamabenberkane.espritlivre.repository.BookRepository;
import com.oussamabenberkane.espritlivre.repository.SearchLogRepository;
import com.oussamabenberkane.espritlivre.repository.SearchTermStatusRepository;
import com.oussamabenberkane.espritlivre.service.dto.search.CatalogMatch;
import com.oussamabenberkane.espritlivre.service.dto.search.Diagnosis;
import com.oussamabenberkane.espritlivre.service.dto.search.DiagnosisResult;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.Badge;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.BookBrief;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.DemandStock;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.DemandStockItem;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.HeatCell;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.InboxItem;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.Kpi;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.Overview;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.TermDelta;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.TermDetail;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.TermRow;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.TodoCounts;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.TrendPoint;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.Trends;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.VariantCount;
import com.oussamabenberkane.espritlivre.service.specs.BookSpecifications;
import com.oussamabenberkane.espritlivre.web.rest.errors.BadRequestAlertException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Everything the admin "Recherches" page shows: what to do today, how search demand evolves,
 * what customers ask for that we cannot sell, and a per-term explorer.
 * Aggregation happens in SQL per term; ranking, statuses and diagnoses are applied here.
 */
@Service
@Transactional(readOnly = true)
public class SearchInsightsService {

    static final int RISING_MIN_COUNT = 3;
    static final int DEMAND_STOCK_TOP_N = 50;
    static final int INBOX_LIMIT = 100;
    static final int TREND_LIST_SIZE = 10;
    static final int TOP_ACTIONS = 3;
    static final int BADGE_DAYS = 30;
    private static final int DEMAND_BOOKS_PER_TERM = 12;
    private static final Duration MATCH_TTL = Duration.ofMinutes(10);
    private static final Duration DEMAND_TTL = Duration.ofMinutes(5);
    private static final DateTimeFormatter CSV_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(SearchPeriod.ZONE);

    private final SearchLogRepository logRepository;
    private final SearchTermStatusRepository statusRepository;
    private final SearchSynonymService synonymService;
    private final SearchDiagnosisService diagnosisService;
    private final BookRepository bookRepository;
    private final Clock clock;

    private final Map<String, Timed<Optional<CatalogMatch>>> matchCache = new ConcurrentHashMap<>();
    private final Map<Integer, Timed<DemandStock>> demandCache = new ConcurrentHashMap<>();

    @Autowired // two constructors (the other takes a Clock, for tests): tell Spring which one to use
    public SearchInsightsService(
        SearchLogRepository logRepository,
        SearchTermStatusRepository statusRepository,
        SearchSynonymService synonymService,
        SearchDiagnosisService diagnosisService,
        BookRepository bookRepository
    ) {
        this(logRepository, statusRepository, synonymService, diagnosisService, bookRepository, Clock.systemUTC());
    }

    SearchInsightsService(
        SearchLogRepository logRepository,
        SearchTermStatusRepository statusRepository,
        SearchSynonymService synonymService,
        SearchDiagnosisService diagnosisService,
        BookRepository bookRepository,
        Clock clock
    ) {
        this.logRepository = logRepository;
        this.statusRepository = statusRepository;
        this.synonymService = synonymService;
        this.diagnosisService = diagnosisService;
        this.bookRepository = bookRepository;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ overview

    public Overview overview(int days) {
        SearchPeriod p = SearchPeriod.of(days, clock);
        List<Term> current = aggregates(p.start(), p.end());
        List<Term> previous = aggregates(p.previousStart(), p.previousEnd());
        Map<LocalDate, long[]> daily = daily(p.start(), p.end());

        long total = sum(current, Term::count);
        long zero = sum(current, Term::zero);
        long prevTotal = sum(previous, Term::count);
        long prevZero = sum(previous, Term::zero);

        Kpi searches = new Kpi(
            total,
            prevTotal == 0 ? null : (double) prevTotal,
            deltaPct(total, prevTotal),
            p.days().stream().map(d -> (double) daily.getOrDefault(d, ZERO)[0]).toList()
        );

        double rate = successRate(total, zero);
        Double prevRate = prevTotal == 0 ? null : successRate(prevTotal, prevZero);
        Kpi successRate = new Kpi(
            round1(rate),
            prevRate == null ? null : round1(prevRate),
            prevRate == null ? null : round1(rate - prevRate),
            p.days().stream().map(d -> {
                long[] c = daily.getOrDefault(d, ZERO);
                return round1(successRate(c[0], c[1]));
            }).toList()
        );

        // Unmet demand: failed searches + searches answered only by out-of-stock or hidden books.
        DemandStock demand = demandStock(days);
        Set<String> stockTerms = new HashSet<>();
        demand.outOfStock().forEach(i -> stockTerms.add(i.term()));
        demand.invisible().forEach(i -> stockTerms.add(i.term()));
        long unmet = zero + answeredSearches(current, stockTerms);
        long prevUnmet = prevZero + answeredSearches(previous, stockTerms);
        Kpi unmetKpi = new Kpi(
            unmet,
            prevTotal == 0 ? null : (double) prevUnmet,
            prevTotal == 0 ? null : deltaPct(unmet, prevUnmet),
            p.days().stream().map(d -> (double) daily.getOrDefault(d, ZERO)[1]).toList()
        );

        long newTerms = logRepository.findTermsFirstSearchedBetween(p.start(), p.end()).size();
        long prevNewTerms = logRepository.findTermsFirstSearchedBetween(p.previousStart(), p.previousEnd()).size();
        Kpi newTermsKpi = new Kpi(
            newTerms,
            prevTotal == 0 ? null : (double) prevNewTerms,
            prevTotal == 0 ? null : deltaPct(newTerms, prevNewTerms),
            List.of()
        );

        List<InboxItem> inbox = inbox(days, SearchTermState.NEW);
        TodoCounts todo = new TodoCounts(
            inbox.stream().filter(i -> i.diagnosis() == Diagnosis.TYPO).count(),
            inbox.stream().filter(i -> i.diagnosis() == Diagnosis.MISSING).count(),
            demand.outOfStock().size() + (long) demand.invisible().size()
        );
        List<InboxItem> topActions = inbox.stream().filter(i -> i.diagnosis() != Diagnosis.NOISE).limit(TOP_ACTIONS).toList();

        return new Overview(searches, successRate, unmetKpi, newTermsKpi, todo, topActions);
    }

    // ------------------------------------------------------------------ inbox

    /**
     * Zero-result terms to act on. {@code NEW} lists terms whose latest search still found nothing and that
     * nobody triaged yet (or that were marked handled and failed again since); other statuses list the
     * terms the admin filed under that status.
     */
    public List<InboxItem> inbox(int days, SearchTermState status) {
        SearchTermState wanted = status == null ? SearchTermState.NEW : status;
        SearchPeriod p = SearchPeriod.of(days, clock);
        Map<String, SearchTermStatus> statuses = statuses();
        Set<String> newTerms = new HashSet<>(logRepository.findTermsFirstSearchedBetween(p.start(), p.end()));

        List<Term> selected = aggregates(p.start(), p.end())
            .stream()
            .filter(t -> t.zero() > 0)
            .filter(t -> {
                SearchTermState state = effectiveState(t, statuses.get(t.term()));
                return wanted == SearchTermState.NEW ? state == SearchTermState.NEW && t.unanswered() : state == wanted;
            })
            .sorted(Comparator.comparingLong(Term::zero).reversed().thenComparing(Term::last, Comparator.reverseOrder()))
            .limit(INBOX_LIMIT)
            .toList();

        Map<String, Map<LocalDate, Long>> dailyByTerm = dailyByTerm(p, selected.stream().map(Term::term).toList());

        return selected
            .stream()
            .map(t -> {
                SearchTermStatus stored = statuses.get(t.term());
                Optional<CatalogMatch> best = cachedBestMatch(t.term());
                Diagnosis diagnosis = SearchDiagnosisService.classify(t.term(), t.zero(), t.distinct(), best);
                Map<LocalDate, Long> perDay = dailyByTerm.getOrDefault(t.term(), Map.of());
                return new InboxItem(
                    t.term(),
                    diagnosis,
                    effectiveState(t, stored),
                    t.zero(),
                    t.distinct(),
                    t.last(),
                    newTerms.contains(t.term()),
                    isReturning(t, stored),
                    diagnosis == Diagnosis.TYPO ? best.orElse(null) : null,
                    p.days().stream().map(d -> perDay.getOrDefault(d, 0L)).toList()
                );
            })
            .toList();
    }

    public Badge badge() {
        return new Badge(inbox(BADGE_DAYS, SearchTermState.NEW).stream().filter(i -> i.diagnosis() != Diagnosis.NOISE).count());
    }

    @Transactional
    public void updateStatus(String rawTerm, SearchTermState status, String note, String login) {
        if (!StringUtils.hasText(rawTerm) || status == null) {
            throw new BadRequestAlertException("Term and status are required", "searchTerm", "termstatusrequired");
        }
        String term = truncate(SearchLogService.normalize(rawTerm));
        Instant now = clock.instant();
        SearchTermStatus stored = statusRepository.findById(term).orElseGet(() -> new SearchTermStatus(term));
        stored.setStatus(status);
        // null = keep the current note (status-only changes, undo); "" clears it
        if (note != null) {
            stored.setNote(StringUtils.hasText(note) ? note.trim() : null);
        }
        if (status == SearchTermState.HANDLED) {
            stored.setHandledAt(now);
        }
        stored.setUpdatedAt(now);
        stored.setUpdatedBy(login);
        statusRepository.save(stored);
    }

    // ------------------------------------------------------------------ trends

    public Trends trends(int days) {
        SearchPeriod p = SearchPeriod.of(days, clock);
        Map<LocalDate, long[]> current = daily(p.start(), p.end());
        Map<LocalDate, long[]> previous = daily(p.previousStart(), p.previousEnd());

        Map<String, Long> cur = counts(aggregates(p.start(), p.end()));
        Map<String, Long> prev = counts(aggregates(p.previousStart(), p.previousEnd()));
        Set<String> all = new HashSet<>(cur.keySet());
        all.addAll(prev.keySet());
        List<TermDelta> deltas = all
            .stream()
            .map(t -> {
                long c = cur.getOrDefault(t, 0L);
                long pr = prev.getOrDefault(t, 0L);
                return new TermDelta(t, c, pr, deltaPct(c, pr));
            })
            .toList();

        return new Trends(
            p.days().stream().map(d -> new TrendPoint(d, current.getOrDefault(d, ZERO)[0])).toList(),
            p.previousDays().stream().map(d -> new TrendPoint(d, previous.getOrDefault(d, ZERO)[0])).toList(),
            rising(deltas),
            falling(deltas),
            deltas
                .stream()
                .filter(d -> d.previous() == 0 && d.current() > 0)
                .sorted(Comparator.comparingLong(TermDelta::current).reversed().thenComparing(TermDelta::term))
                .limit(TREND_LIST_SIZE)
                .toList()
        );
    }

    /** Terms searched at least {@link #RISING_MIN_COUNT} times that grew the most (in searches) vs the previous window. */
    static List<TermDelta> rising(List<TermDelta> deltas) {
        return deltas
            .stream()
            .filter(d -> d.current() >= RISING_MIN_COUNT && d.previous() > 0 && d.current() > d.previous())
            .sorted(Comparator.comparingLong((TermDelta d) -> d.current() - d.previous()).reversed().thenComparing(TermDelta::term))
            .limit(TREND_LIST_SIZE)
            .toList();
    }

    static List<TermDelta> falling(List<TermDelta> deltas) {
        return deltas
            .stream()
            .filter(d -> d.previous() >= RISING_MIN_COUNT && d.current() < d.previous())
            .sorted(Comparator.comparingLong((TermDelta d) -> d.previous() - d.current()).reversed().thenComparing(TermDelta::term))
            .limit(TREND_LIST_SIZE)
            .toList();
    }

    public List<HeatCell> heatmap(int days) {
        SearchPeriod p = SearchPeriod.of(days, clock);
        return logRepository
            .findHeatmap(p.start(), p.end())
            .stream()
            .map(h -> new HeatCell(h.getDayOfWeek().intValue(), h.getHour().intValue(), h.getSearchCount().longValue()))
            .toList();
    }

    // ------------------------------------------------------------------ demand vs stock

    /**
     * For the most searched terms, what the catalogue can actually offer: terms whose matching books are all
     * out of stock (no preorder), and terms that only match hidden books (inactive or not visible in catalog).
     * Unknown stock ({@code null}) is not counted as out of stock.
     */
    public DemandStock demandStock(int days) {
        Instant now = clock.instant();
        Timed<DemandStock> cached = demandCache.get(days);
        if (cached != null && cached.expires().isAfter(now)) {
            return cached.value();
        }
        SearchPeriod p = SearchPeriod.of(days, clock);
        List<Term> top = aggregates(p.start(), p.end())
            .stream()
            .sorted(Comparator.comparingLong(Term::count).reversed().thenComparing(Term::term))
            .limit(DEMAND_STOCK_TOP_N)
            .toList();

        List<DemandStockItem> outOfStock = new ArrayList<>();
        List<DemandStockItem> invisible = new ArrayList<>();
        for (Term t : top) {
            List<Book> books = bookRepository
                .findAll(
                    BookSpecifications.searchByText(t.term(), synonymService.resolve(t.term())).and(notDeleted()),
                    PageRequest.of(0, DEMAND_BOOKS_PER_TERM)
                )
                .getContent();
            if (books.isEmpty()) {
                continue;
            }
            List<Book> visible = books.stream().filter(SearchInsightsService::isVisible).toList();
            if (visible.isEmpty()) {
                invisible.add(new DemandStockItem(t.term(), t.count(), books.stream().map(SearchInsightsService::brief).toList()));
            } else if (visible.stream().allMatch(SearchInsightsService::isOutOfStock)) {
                outOfStock.add(new DemandStockItem(t.term(), t.count(), visible.stream().map(SearchInsightsService::brief).toList()));
            }
        }
        DemandStock result = new DemandStock(outOfStock, invisible);
        demandCache.put(days, new Timed<>(result, now.plus(DEMAND_TTL)));
        return result;
    }

    /** Soft-deleted books are filtered in SQL, before paging, so they cannot crowd out real matches. */
    private static Specification<Book> notDeleted() {
        return (root, query, builder) -> builder.isNull(root.get("deletedAt"));
    }

    static boolean isVisible(Book b) {
        return Boolean.TRUE.equals(b.getActive()) && !Boolean.FALSE.equals(b.getVisibleInCatalog());
    }

    static boolean isOutOfStock(Book b) {
        return b.getPreorderDate() == null && b.getStockQuantity() != null && b.getStockQuantity() <= 0;
    }

    private static BookBrief brief(Book b) {
        return new BookBrief(b.getId(), b.getTitle(), b.getStockQuantity(), b.getCoverImageUrl());
    }

    // ------------------------------------------------------------------ explorer

    public Page<TermRow> terms(int days, String q, String results, SearchTermState status, boolean loggedInOnly, Pageable pageable) {
        List<TermRow> rows = termRows(days, q, results, status, loggedInOnly);
        int from = (int) Math.min(pageable.getOffset(), rows.size());
        int to = Math.min(from + pageable.getPageSize(), rows.size());
        return new PageImpl<>(rows.subList(from, to), pageable, rows.size());
    }

    /**
     * @param results {@code zero}: latest search found nothing; {@code some}: latest search found something; else all
     */
    public List<TermRow> termRows(int days, String q, String results, SearchTermState status, boolean loggedInOnly) {
        SearchPeriod p = SearchPeriod.of(days, clock);
        Map<String, SearchTermStatus> statuses = statuses();
        String needle = StringUtils.hasText(q) ? SearchLogService.normalize(q) : null;
        return aggregates(p.start(), p.end())
            .stream()
            .filter(t -> needle == null || t.term().contains(needle))
            .filter(t -> !"zero".equals(results) || t.unanswered())
            .filter(t -> !"some".equals(results) || !t.unanswered())
            .filter(t -> !loggedInOnly || t.loggedIn())
            .map(t ->
                new TermRow(
                    t.term(),
                    t.count(),
                    t.distinct(),
                    round1(t.avgResults()),
                    t.zero(),
                    effectiveState(t, statuses.get(t.term())),
                    t.last()
                )
            )
            .filter(r -> status == null || r.status() == status)
            .sorted(Comparator.comparingLong(TermRow::count).reversed().thenComparing(TermRow::lastSearchedAt, Comparator.reverseOrder()))
            .toList();
    }

    /** UTF-8 with BOM and ';' separator, so Excel (French locale) opens it with accents and columns right. */
    public String exportCsv(int days, String q, String results, SearchTermState status, boolean loggedInOnly) {
        StringBuilder csv = new StringBuilder("﻿");
        csv.append("Terme;Recherches;Personnes;Résultats moyens;Statut;Dernière recherche\n");
        for (TermRow r : termRows(days, q, results, status, loggedInOnly)) {
            csv
                .append(csvCell(r.term()))
                .append(';')
                .append(r.count())
                .append(';')
                .append(r.distinctSearchers())
                .append(';')
                .append(String.format(Locale.FRANCE, "%.1f", r.avgResults()))
                .append(';')
                .append(statusLabel(r.status()))
                .append(';')
                .append(r.lastSearchedAt() == null ? "" : CSV_DATE.format(r.lastSearchedAt()))
                .append('\n');
        }
        return csv.toString();
    }

    static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(";") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    static String statusLabel(SearchTermState state) {
        return switch (state) {
            case NEW -> "À traiter";
            case TO_ORDER -> "À commander";
            case HANDLED -> "Traité";
            case IGNORED -> "Ignoré";
        };
    }

    public TermDetail term(String rawTerm, int days) {
        if (!StringUtils.hasText(rawTerm)) {
            throw new BadRequestAlertException("Term is required", "searchTerm", "termrequired");
        }
        String term = SearchLogService.normalize(rawTerm);
        SearchPeriod p = SearchPeriod.of(days, clock);
        Term t = aggregates(p.start(), p.end())
            .stream()
            .filter(a -> a.term().equals(term))
            .findFirst()
            .orElse(new Term(term, 0, 0, 0, 0, null, null, false));
        SearchTermStatus stored = statusRepository.findById(term).orElse(null);
        Map<LocalDate, Long> perDay = dailyByTerm(p, List.of(term)).getOrDefault(term, Map.of());
        Optional<CatalogMatch> best = cachedBestMatch(term);
        Diagnosis diagnosis = SearchDiagnosisService.classify(term, t.zero(), t.distinct(), best);

        return new TermDetail(
            term,
            p.days().stream().map(d -> new TrendPoint(d, perDay.getOrDefault(d, 0L))).toList(),
            logRepository.findVariants(term, p.start()).stream().map(v -> new VariantCount(v.getRaw(), v.getSearchCount().longValue())).toList(),
            logRepository.findSearcherLogins(term, p.start()),
            logRepository.countAnonymousVisitors(term, p.start()),
            effectiveState(t, stored),
            stored == null ? null : stored.getNote(),
            synonymService.findByTerm(term).orElse(null),
            new DiagnosisResult(diagnosis, diagnosis == Diagnosis.TYPO ? best.orElse(null) : null),
            t.count(),
            t.zero()
        );
    }

    // ------------------------------------------------------------------ helpers

    /** One aggregated term over a window. {@code unanswered}: its latest search found nothing. */
    record Term(String term, long count, long distinct, double avgResults, long zero, Instant last, Instant lastZero, boolean loggedIn) {
        boolean unanswered() {
            return lastZero != null && lastZero.equals(last);
        }
    }

    private record Timed<T>(T value, Instant expires) {}

    private static final long[] ZERO = { 0, 0 };

    List<Term> aggregates(Instant start, Instant end) {
        return logRepository
            .findTermAggregates(start, end)
            .stream()
            .map(a ->
                new Term(
                    a.getTerm(),
                    num(a.getSearchCount()),
                    num(a.getDistinctSearchers()),
                    a.getAvgResults() == null ? 0 : a.getAvgResults().doubleValue(),
                    num(a.getZeroCount()),
                    instant(a.getLastSearchedAtMs()),
                    instant(a.getLastZeroAtMs()),
                    Boolean.TRUE.equals(a.getHasLoggedIn())
                )
            )
            .toList();
    }

    /** day → {searches, zero-result searches}, Africa/Algiers days. */
    private Map<LocalDate, long[]> daily(Instant start, Instant end) {
        Map<LocalDate, long[]> out = new HashMap<>();
        logRepository
            .findDailyCounts(start, end)
            .forEach(d -> out.put(d.getDay().toLocalDate(), new long[] { num(d.getSearchCount()), num(d.getZeroCount()) }));
        return out;
    }

    private Map<String, Map<LocalDate, Long>> dailyByTerm(SearchPeriod p, Collection<String> terms) {
        Map<String, Map<LocalDate, Long>> out = new HashMap<>();
        if (terms.isEmpty()) {
            return out;
        }
        logRepository
            .findDailyCountsForTerms(p.start(), p.end(), terms)
            .forEach(d -> out.computeIfAbsent(d.getTerm(), k -> new HashMap<>()).put(d.getDay().toLocalDate(), num(d.getSearchCount())));
        return out;
    }

    /** Triaged terms only: the table stays small, so it is read whole. */
    private Map<String, SearchTermStatus> statuses() {
        return statusRepository.findAll().stream().collect(Collectors.toMap(SearchTermStatus::getNormalizedTerm, Function.identity()));
    }

    /** No stored status → NEW; handled but failing again since → NEW (returning). */
    static SearchTermState effectiveState(Term t, SearchTermStatus stored) {
        if (stored == null || stored.getStatus() == null) {
            return SearchTermState.NEW;
        }
        return isReturning(t, stored) ? SearchTermState.NEW : stored.getStatus();
    }

    static boolean isReturning(Term t, SearchTermStatus stored) {
        return (
            stored != null &&
            stored.getStatus() == SearchTermState.HANDLED &&
            stored.getHandledAt() != null &&
            t.lastZero() != null &&
            t.lastZero().isAfter(stored.getHandledAt())
        );
    }

    private Optional<CatalogMatch> cachedBestMatch(String term) {
        Instant now = clock.instant();
        Timed<Optional<CatalogMatch>> cached = matchCache.get(term);
        if (cached != null && cached.expires().isAfter(now)) {
            return cached.value();
        }
        Optional<CatalogMatch> best = diagnosisService.bestMatch(term);
        if (matchCache.size() > 5000) {
            matchCache.clear();
        }
        matchCache.put(term, new Timed<>(best, now.plus(MATCH_TTL)));
        return best;
    }

    private static long answeredSearches(List<Term> terms, Set<String> stockTerms) {
        return terms.stream().filter(t -> stockTerms.contains(t.term())).mapToLong(t -> t.count() - t.zero()).sum();
    }

    private static Map<String, Long> counts(List<Term> terms) {
        return terms.stream().collect(Collectors.toMap(Term::term, Term::count, Long::sum));
    }

    private static long sum(List<Term> terms, java.util.function.ToLongFunction<Term> f) {
        return terms.stream().mapToLong(f).sum();
    }

    static Double deltaPct(long current, long previous) {
        return previous == 0 ? null : round1((current - previous) * 100.0 / previous);
    }

    static double successRate(long total, long zero) {
        return total == 0 ? 100.0 : 100.0 * (total - zero) / total;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static long num(Number n) {
        return n == null ? 0L : n.longValue();
    }

    private static Instant instant(Number epochMillis) {
        return epochMillis == null ? null : Instant.ofEpochMilli(epochMillis.longValue());
    }

    private static String truncate(String value) {
        return value.length() <= 255 ? value : value.substring(0, 255);
    }
}
