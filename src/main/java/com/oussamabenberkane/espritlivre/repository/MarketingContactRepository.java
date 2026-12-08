package com.oussamabenberkane.espritlivre.repository;

import com.oussamabenberkane.espritlivre.domain.MarketingContact;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingChannel;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingContactStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MarketingContactRepository extends JpaRepository<MarketingContact, Long>, JpaSpecificationExecutor<MarketingContact> {
    Optional<MarketingContact> findOneByChannelAndAddress(MarketingChannel channel, String address);

    Optional<MarketingContact> findOneByToken(String token);

    List<MarketingContact> findAllByChannelAndStatusOrderByConsentedAtAsc(MarketingChannel channel, MarketingContactStatus status);

    List<MarketingContact> findAllByChannelAndAddressIn(MarketingChannel channel, List<String> addresses);

    interface StatusCount {
        MarketingChannel getChannel();
        MarketingContactStatus getStatus();
        long getTotal();
    }

    @Query("select c.channel as channel, c.status as status, count(c) as total from MarketingContact c group by c.channel, c.status")
    List<StatusCount> countByChannelAndStatus();

    interface WeeklySignups {
        String getWeekStart();
        String getChannel();
        Number getTotal();
    }

    /** New consents per ISO week (Algiers time) and channel, last {@code weeks} weeks. */
    @Query(
        value = """
        select to_char(date_trunc('week', (c.consented_at at time zone 'UTC') at time zone 'Africa/Algiers'), 'YYYY-MM-DD') as weekStart,
               c.channel as channel, count(*) as total
          from marketing_contact c
         where c.consented_at >= now() - make_interval(weeks => :weeks)
         group by 1, 2
         order by 1
        """,
        nativeQuery = true
    )
    List<WeeklySignups> weeklySignups(@Param("weeks") int weeks);

    interface PastCustomer {
        String getEmail();
        String getFirstName();
        String getLastName();
    }

    /**
     * Past customers who never answered: e-mails of non-cancelled active orders and of customer
     * accounts, lower-cased and de-duplicated, absent from the register whatever their status
     * (an unsubscribed person must never be asked again). Most recent name wins.
     */
    @Query(
        value = """
        with emails as (
            select lower(trim(o.email)) as email,
                   split_part(trim(o.full_name), ' ', 1) as first_name,
                   nullif(trim(substr(trim(o.full_name), length(split_part(trim(o.full_name), ' ', 1)) + 1)), '') as last_name,
                   o.created_at as seen_at
              from jhi_order o
             where o.active = true and o.status <> 'CANCELLED'
               and o.email is not null and o.email like '%_@_%._%'
            union all
            select lower(trim(u.email)), u.first_name, u.last_name, u.created_date
              from jhi_user u
             where u.email is not null and u.email like '%_@_%._%'
        ),
        latest as (
            select distinct on (email) email, first_name, last_name
              from emails
             order by email, seen_at desc nulls last
        )
        select l.email as email, l.first_name as firstName, l.last_name as lastName
          from latest l
         where not exists (
               select 1 from marketing_contact c where c.channel = 'EMAIL' and c.address = l.email)
         order by l.email
        """,
        nativeQuery = true
    )
    List<PastCustomer> findPastCustomersToAsk();
}
