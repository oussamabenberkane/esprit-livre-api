package com.oussamabenberkane.espritlivre.service.dto.customer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One order of a customer, as shown on the admin user sheet.
 *
 * @param matchedBy how the order was attributed to the account: ACCOUNT, PHONE or EMAIL
 */
public record CustomerOrderDTO(
    Long id,
    String uniqueId,
    String status,
    Instant createdAt,
    BigDecimal totalAmount,
    BigDecimal shippingCost,
    String wilaya,
    String city,
    String matchedBy,
    List<Item> items
) {
    /**
     * @param bookId set for a book line, used for the cover
     * @param packId set for a pack line
     */
    public record Item(String title, Integer quantity, BigDecimal unitPrice, BigDecimal totalPrice, Long bookId, Long packId) {}
}
