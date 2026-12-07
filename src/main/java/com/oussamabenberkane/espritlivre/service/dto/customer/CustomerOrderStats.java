package com.oussamabenberkane.espritlivre.service.dto.customer;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What one customer account has ordered, across every order that matches it
 * (linked to the account, same phone or same e-mail).
 *
 * @param orderCount non-cancelled orders
 * @param totalSpent gross total of delivered orders (shipping included)
 * @param inProgressAmount gross total of pending, confirmed and shipped orders
 */
public record CustomerOrderStats(
    long orderCount,
    long deliveredCount,
    long inProgressCount,
    long cancelledCount,
    BigDecimal totalSpent,
    BigDecimal inProgressAmount,
    Instant firstOrderAt,
    Instant lastOrderAt
) {
    public static final CustomerOrderStats NONE = new CustomerOrderStats(0, 0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO, null, null);
}
