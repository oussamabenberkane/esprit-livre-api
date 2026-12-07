package com.oussamabenberkane.espritlivre.repository;

import com.oussamabenberkane.espritlivre.domain.SearchLog;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface SearchLogRepository extends JpaRepository<SearchLog, Long> {

    boolean existsByVisitorIdAndNormalizedTermAndSearchedAtAfter(String visitorId, String normalizedTerm, Instant after);

    boolean existsByUserLoginAndNormalizedTermAndSearchedAtAfter(String userLogin, String normalizedTerm, Instant after);

    long countBySearchedAtGreaterThanEqual(Instant since);

    long countBySearchedAtGreaterThanEqualAndResultsCount(Instant since, Integer resultsCount);

    @Query("select count(distinct s.normalizedTerm) from SearchLog s where s.searchedAt >= :since")
    long countDistinctTermsSince(@Param("since") Instant since);

    @Query(
        "select s.normalizedTerm as term, count(s) as searchCount, avg(s.resultsCount) as avgResults, max(s.searchedAt) as lastSearchedAt " +
        "from SearchLog s where s.searchedAt >= :since " +
        "group by s.normalizedTerm order by count(s) desc, max(s.searchedAt) desc"
    )
    List<SearchTermStatProjection> findTopTermsSince(@Param("since") Instant since, Pageable pageable);

    @Query(
        "select s.normalizedTerm as term, count(s) as searchCount, avg(s.resultsCount) as avgResults, max(s.searchedAt) as lastSearchedAt " +
        "from SearchLog s where s.searchedAt >= :since and s.resultsCount = 0 " +
        "group by s.normalizedTerm order by count(s) desc, max(s.searchedAt) desc"
    )
    List<SearchTermStatProjection> findTopZeroResultTermsSince(@Param("since") Instant since, Pageable pageable);

    @Query(
        value = "select cast(searched_at as date) as day, count(*) as searchCount " +
                "from search_log where searched_at >= :since " +
                "group by cast(searched_at as date) order by day",
        nativeQuery = true
    )
    List<SearchTrendProjection> findDailyTrendSince(@Param("since") Instant since);

    Page<SearchLog> findAllByOrderBySearchedAtDesc(Pageable pageable);

    /**
     * Closest book title or author name to a term (pg_trgm word_similarity, accent-insensitive).
     */
    @Query(
        value = "select label, kind, sim, bookCount from (" +
                "  select b.title as label, 'BOOK' as kind, " +
                "         word_similarity(unaccent(lower(:term)), unaccent(lower(b.title))) as sim, 1 as bookCount " +
                "  from book b where b.deleted_at is null " +
                "  union all " +
                "  select a.name as label, 'AUTHOR' as kind, " +
                "         word_similarity(unaccent(lower(:term)), unaccent(lower(a.name))) as sim, " +
                "         (select count(*) from book b2 where b2.author_id = a.id and b2.deleted_at is null) as bookCount " +
                "  from author a where a.deleted_at is null" +
                ") m order by sim desc, bookCount desc limit 1",
        nativeQuery = true
    )
    List<CatalogMatchProjection> findBestCatalogMatch(@Param("term") String term);

    // ---- Insights (Recherches page). Timestamps are stored in UTC (hibernate.jdbc.time_zone);
    // epoch millis are computed in SQL to avoid driver time-zone conversions, and calendar
    // buckets use the business time zone Africa/Algiers.

    @Query(
        value = """
            select s.normalized_term as term,
                   count(*) as searchCount,
                   count(distinct coalesce(nullif(s.user_login, 'anonymousUser'), s.visitor_id)) as distinctSearchers,
                   avg(s.results_count) as avgResults,
                   sum(case when s.results_count = 0 then 1 else 0 end) as zeroCount,
                   cast(extract(epoch from max(s.searched_at)) * 1000 as bigint) as lastSearchedAtMs,
                   cast(extract(epoch from max(case when s.results_count = 0 then s.searched_at end)) * 1000 as bigint) as lastZeroAtMs,
                   bool_or(s.user_login is not null and s.user_login <> 'anonymousUser') as hasLoggedIn
            from search_log s
            where s.searched_at >= :start and s.searched_at < :end
            group by s.normalized_term
            """,
        nativeQuery = true
    )
    List<TermAggregateProjection> findTermAggregates(@Param("start") Instant start, @Param("end") Instant end);

    @Query(
        value = """
            select cast(((s.searched_at at time zone 'UTC') at time zone 'Africa/Algiers') as date) as day,
                   count(*) as searchCount,
                   sum(case when s.results_count = 0 then 1 else 0 end) as zeroCount
            from search_log s
            where s.searched_at >= :start and s.searched_at < :end
            group by 1
            """,
        nativeQuery = true
    )
    List<DailyProjection> findDailyCounts(@Param("start") Instant start, @Param("end") Instant end);

    @Query(
        value = """
            select s.normalized_term as term, cast(((s.searched_at at time zone 'UTC') at time zone 'Africa/Algiers') as date) as day, count(*) as searchCount
            from search_log s
            where s.searched_at >= :start and s.searched_at < :end and s.normalized_term in (:terms)
            group by 1, 2
            """,
        nativeQuery = true
    )
    List<TermDailyProjection> findDailyCountsForTerms(
        @Param("start") Instant start,
        @Param("end") Instant end,
        @Param("terms") Collection<String> terms
    );

    @Query(
        value = """
            select cast(extract(isodow from ((s.searched_at at time zone 'UTC') at time zone 'Africa/Algiers')) as integer) as dayOfWeek,
                   cast(extract(hour from ((s.searched_at at time zone 'UTC') at time zone 'Africa/Algiers')) as integer) as hour,
                   count(*) as searchCount
            from search_log s
            where s.searched_at >= :start and s.searched_at < :end
            group by 1, 2
            """,
        nativeQuery = true
    )
    List<HeatProjection> findHeatmap(@Param("start") Instant start, @Param("end") Instant end);

    /** Terms whose very first search (whole history) falls in [start, end). */
    @Query(
        value = """
            select t.normalized_term from (
                select normalized_term, min(searched_at) as first_at from search_log group by normalized_term
            ) t
            where t.first_at >= :start and t.first_at < :end
            """,
        nativeQuery = true
    )
    List<String> findTermsFirstSearchedBetween(@Param("start") Instant start, @Param("end") Instant end);

    @Query(
        value = """
            select s.search_term as raw, count(*) as searchCount
            from search_log s
            where s.normalized_term = :term and s.searched_at >= :start
            group by s.search_term order by 2 desc limit 20
            """,
        nativeQuery = true
    )
    List<VariantProjection> findVariants(@Param("term") String term, @Param("start") Instant start);

    @Query(
        value = """
            select distinct s.user_login from search_log s
            where s.normalized_term = :term and s.searched_at >= :start
              and s.user_login is not null and s.user_login <> 'anonymousUser'
            limit 50
            """,
        nativeQuery = true
    )
    List<String> findSearcherLogins(@Param("term") String term, @Param("start") Instant start);

    @Query(
        value = """
            select count(distinct s.visitor_id) from search_log s
            where s.normalized_term = :term and s.searched_at >= :start
              and (s.user_login is null or s.user_login = 'anonymousUser') and s.visitor_id is not null
            """,
        nativeQuery = true
    )
    long countAnonymousVisitors(@Param("term") String term, @Param("start") Instant start);

    interface TermAggregateProjection {
        String getTerm();
        Number getSearchCount();
        Number getDistinctSearchers();
        Number getAvgResults();
        Number getZeroCount();
        Number getLastSearchedAtMs();
        Number getLastZeroAtMs();
        Boolean getHasLoggedIn();
    }

    interface DailyProjection {
        java.sql.Date getDay();
        Number getSearchCount();
        Number getZeroCount();
    }

    interface TermDailyProjection {
        String getTerm();
        java.sql.Date getDay();
        Number getSearchCount();
    }

    interface HeatProjection {
        Number getDayOfWeek();
        Number getHour();
        Number getSearchCount();
    }

    interface VariantProjection {
        String getRaw();
        Number getSearchCount();
    }

    interface CatalogMatchProjection {
        String getLabel();
        String getKind();
        Number getSim();
        Number getBookCount();
    }

    interface SearchTermStatProjection {
        String getTerm();
        long getSearchCount();
        Double getAvgResults();
        Instant getLastSearchedAt();
    }

    interface SearchTrendProjection {
        java.sql.Date getDay();
        long getSearchCount();
    }
}
