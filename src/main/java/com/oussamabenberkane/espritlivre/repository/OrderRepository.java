package com.oussamabenberkane.espritlivre.repository;

import com.oussamabenberkane.espritlivre.domain.Order;
import com.oussamabenberkane.espritlivre.service.specs.OrderSpecifications;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA repository for the Order entity.
 */
@Repository
public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {

    /**
     * Override findAll() to only return active (non-soft-deleted) orders.
     */
    @Override
    default List<Order> findAll() {
        return findAll(OrderSpecifications.activeOnly());
    }

    /**
     * Override findAll(Pageable) to only return active (non-soft-deleted) orders.
     */
    @Override
    default Page<Order> findAll(Pageable pageable) {
        return findAll(OrderSpecifications.activeOnly(), pageable);
    }

    /**
     * Override findById() to only return active (non-soft-deleted) orders.
     */
    @Override
    default Optional<Order> findById(Long id) {
        return findOne(OrderSpecifications.activeOnly().and((root, query, builder) ->
            builder.equal(root.get("id"), id)));
    }

    @Query("select jhiOrder from Order jhiOrder where jhiOrder.user.login = ?#{authentication.name} and jhiOrder.active = true")
    List<Order> findByUserIsCurrentUser();

    default Optional<Order> findOneWithEagerRelationships(Long id) {
        return this.findOneWithToOneRelationships(id);
    }

    default List<Order> findAllWithEagerRelationships() {
        return this.findAllWithToOneRelationships();
    }

    default Page<Order> findAllWithEagerRelationships(Pageable pageable) {
        return this.findAllWithToOneRelationships(pageable);
    }

    @Query(
        value = "select jhiOrder from Order jhiOrder left join fetch jhiOrder.user where jhiOrder.active = true",
        countQuery = "select count(jhiOrder) from Order jhiOrder where jhiOrder.active = true"
    )
    Page<Order> findAllWithToOneRelationships(Pageable pageable);

    @Query("select jhiOrder from Order jhiOrder left join fetch jhiOrder.user where jhiOrder.active = true")
    List<Order> findAllWithToOneRelationships();

    @Query("select jhiOrder from Order jhiOrder left join fetch jhiOrder.user where jhiOrder.id =:id and jhiOrder.active = true")
    Optional<Order> findOneWithToOneRelationships(@Param("id") Long id);

    @Query("select distinct jhiOrder from Order jhiOrder left join fetch jhiOrder.user where jhiOrder.user.login = ?#{authentication.name} and jhiOrder.active = true")
    Page<Order> findByCurrentUser(Specification<Order> spec, Pageable pageable);

    @Query("select jhiOrder from Order jhiOrder where jhiOrder.id = :id and jhiOrder.user.login = ?#{authentication.name} and jhiOrder.active = true")
    Optional<Order> findOneByIdAndCurrentUser(@Param("id") Long id);

    @Query("select o.uniqueId from Order o where o.uniqueId like :prefix% order by o.uniqueId desc")
    List<String> findUniqueIdsByPrefix(@Param("prefix") String prefix);

    default String findMaxUniqueIdByPrefix(String prefix) {
        List<String> uniqueIds = findUniqueIdsByPrefix(prefix);
        return uniqueIds.isEmpty() ? null : uniqueIds.get(0);
    }

    /**
     * Find all orders with no user (guest orders) and matching phone number.
     *
     * @param phone the normalized phone number to search for
     * @return list of guest orders with matching phone number
     */
    @Query("select o from Order o where o.user is null and o.phone = :phone and o.active = true")
    List<Order> findByUserIsNullAndPhone(@Param("phone") String phone);

    /**
     * Find an order by its unique ID (active orders only).
     *
     * @param uniqueId the unique order ID (e.g., "EL-2026-0001")
     * @return the order if found and active
     */
    @Query("select o from Order o where o.uniqueId = :uniqueId and o.active = true")
    Optional<Order> findByUniqueIdAndActiveTrue(@Param("uniqueId") String uniqueId);

    /**
     * Matches every active order to the customer accounts it belongs to. An order belongs to an
     * account when it is linked to it, was created by it, carries the same phone number (last 9
     * digits, so "0550…", "+213550…", "213550…" and "550…" agree) or the same e-mail.
     * Most orders are guest orders, so the account link alone misses them.
     * matched_by says which rule found the order: ACCOUNT, then PHONE, then EMAIL.
     */
    String CUSTOMER_ORDER_MATCH =
        """
        with cu as materialized (
            select u.id as user_id, u.login as login,
                   right(regexp_replace(coalesce(u.phone, ''), '\\D', '', 'g'), 9) as p9,
                   lower(trim(coalesce(u.email, ''))) as em
            from jhi_user u
            where u.id in (:userIds)
        ),
        co as materialized (
            select o.id, o.user_id, o.created_by, o.status, o.total_amount, o.created_at,
                   right(regexp_replace(coalesce(o.phone, ''), '\\D', '', 'g'), 9) as p9,
                   lower(trim(coalesce(o.email, ''))) as em
            from jhi_order o
            where coalesce(o.active, true)
        ),
        hits as (
            select cu.user_id as customer_id, co.id as order_id, 1 as rule from cu join co on co.user_id = cu.user_id
            union all
            select cu.user_id, co.id, 1 from cu join co on co.created_by = cu.login
            union all
            select cu.user_id, co.id, 2 from cu join co on co.p9 = cu.p9 where length(cu.p9) = 9
            union all
            select cu.user_id, co.id, 3 from cu join co on co.em = cu.em where cu.em <> ''
        ),
        best as (
            select customer_id, order_id, min(rule) as rule from hits group by customer_id, order_id
        ),
        mt as (
            select best.customer_id, best.order_id, co.status, co.total_amount, co.created_at,
                   case best.rule when 1 then 'ACCOUNT' when 2 then 'PHONE' else 'EMAIL' end as matched_by
            from best join co on co.id = best.order_id
        )
        """;

    /**
     * Per-account order statistics, one row per account that has at least one matching order.
     * Amounts are gross order totals (shipping included), like the dashboard.
     */
    @Query(
        value = CUSTOMER_ORDER_MATCH +
        """
        select customer_id as userId,
               count(*) filter (where status not in ('CANCELLED', 'NO_ANSWER')) as orderCount,
               count(*) filter (where status = 'DELIVERED') as deliveredCount,
               count(*) filter (where status in ('PENDING', 'CALLBACK', 'CONFIRMED', 'SHIPPED')) as inProgressCount,
               count(*) filter (where status = 'CANCELLED') as cancelledCount,
               coalesce(sum(total_amount) filter (where status = 'DELIVERED'), 0) as totalSpent,
               coalesce(sum(total_amount) filter (where status in ('PENDING', 'CALLBACK', 'CONFIRMED', 'SHIPPED')), 0) as inProgressAmount,
               cast(extract(epoch from min(created_at)) * 1000 as bigint) as firstOrderAtMs,
               cast(extract(epoch from max(created_at)) * 1000 as bigint) as lastOrderAtMs
        from mt
        group by customer_id
        """,
        nativeQuery = true
    )
    List<CustomerOrderStatsProjection> findCustomerOrderStats(@Param("userIds") List<String> userIds);

    /**
     * The orders matching one account, most recent first, with the rule that matched each.
     */
    @Query(
        value = CUSTOMER_ORDER_MATCH +
        """
        select order_id as orderId, matched_by as matchedBy
        from mt
        order by created_at desc nulls last, order_id desc
        limit :maxOrders
        """,
        nativeQuery = true
    )
    List<CustomerOrderMatchProjection> findCustomerOrderMatches(
        @Param("userIds") List<String> userIds,
        @Param("maxOrders") int maxOrders
    );

    /**
     * Loads orders with their items, books and packs in one query.
     */
    @Query(
        "select distinct o from Order o " +
        "left join fetch o.orderItems i left join fetch i.book left join fetch i.bookPack " +
        "where o.id in :ids"
    )
    List<Order> findAllWithItemsByIdIn(@Param("ids") List<Long> ids);

    interface CustomerOrderStatsProjection {
        String getUserId();
        Number getOrderCount();
        Number getDeliveredCount();
        Number getInProgressCount();
        Number getCancelledCount();
        BigDecimal getTotalSpent();
        BigDecimal getInProgressAmount();
        Number getFirstOrderAtMs();
        Number getLastOrderAtMs();
    }

    interface CustomerOrderMatchProjection {
        Number getOrderId();
        String getMatchedBy();
    }
}
