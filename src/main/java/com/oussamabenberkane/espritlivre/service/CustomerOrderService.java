package com.oussamabenberkane.espritlivre.service;

import com.oussamabenberkane.espritlivre.domain.Order;
import com.oussamabenberkane.espritlivre.domain.OrderItem;
import com.oussamabenberkane.espritlivre.repository.OrderRepository;
import com.oussamabenberkane.espritlivre.repository.OrderRepository.CustomerOrderMatchProjection;
import com.oussamabenberkane.espritlivre.repository.OrderRepository.CustomerOrderStatsProjection;
import com.oussamabenberkane.espritlivre.service.dto.customer.CustomerOrderDTO;
import com.oussamabenberkane.espritlivre.service.dto.customer.CustomerOrderStats;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Attributes orders to customer accounts. Most orders are placed as a guest, so an order belongs to
 * an account when it is linked to it, or carries the account's phone number or e-mail.
 */
@Service
@Transactional(readOnly = true)
public class CustomerOrderService {

    static final int MAX_ORDERS = 100;

    private final OrderRepository orderRepository;

    public CustomerOrderService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    /**
     * Order statistics for each given account; accounts without any order are absent from the map.
     */
    public Map<String, CustomerOrderStats> statsFor(Collection<String> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return orderRepository
            .findCustomerOrderStats(List.copyOf(userIds))
            .stream()
            .collect(Collectors.toMap(CustomerOrderStatsProjection::getUserId, CustomerOrderService::toStats, (a, b) -> a));
    }

    /**
     * The account's orders, most recent first (at most {@value #MAX_ORDERS}), with their items.
     */
    public List<CustomerOrderDTO> ordersOf(String userId) {
        List<CustomerOrderMatchProjection> matches = orderRepository.findCustomerOrderMatches(List.of(userId), MAX_ORDERS);
        if (matches.isEmpty()) {
            return List.of();
        }
        Map<Long, String> matchedByOrderId = new LinkedHashMap<>();
        for (CustomerOrderMatchProjection match : matches) {
            matchedByOrderId.putIfAbsent(match.getOrderId().longValue(), match.getMatchedBy());
        }
        Map<Long, Order> ordersById = orderRepository
            .findAllWithItemsByIdIn(List.copyOf(matchedByOrderId.keySet()))
            .stream()
            .collect(Collectors.toMap(Order::getId, Function.identity(), (a, b) -> a));

        return matchedByOrderId
            .entrySet()
            .stream()
            .filter(entry -> ordersById.containsKey(entry.getKey()))
            .map(entry -> toDto(ordersById.get(entry.getKey()), entry.getValue()))
            .toList();
    }

    static CustomerOrderStats toStats(CustomerOrderStatsProjection p) {
        return new CustomerOrderStats(
            toLong(p.getOrderCount()),
            toLong(p.getDeliveredCount()),
            toLong(p.getInProgressCount()),
            toLong(p.getCancelledCount()),
            p.getTotalSpent() != null ? p.getTotalSpent() : BigDecimal.ZERO,
            p.getInProgressAmount() != null ? p.getInProgressAmount() : BigDecimal.ZERO,
            toInstant(p.getFirstOrderAtMs()),
            toInstant(p.getLastOrderAtMs())
        );
    }

    static CustomerOrderDTO toDto(Order order, String matchedBy) {
        List<CustomerOrderDTO.Item> items = order
            .getOrderItems()
            .stream()
            .sorted(Comparator.comparing(OrderItem::getId, Comparator.nullsLast(Comparator.naturalOrder())))
            .map(CustomerOrderService::toItem)
            .toList();
        return new CustomerOrderDTO(
            order.getId(),
            order.getUniqueId(),
            order.getStatus() != null ? order.getStatus().name() : null,
            order.getCreatedAt() != null ? order.getCreatedAt().toInstant() : null,
            order.getTotalAmount(),
            order.getShippingCost(),
            order.getWilaya(),
            order.getCity(),
            matchedBy,
            items
        );
    }

    private static CustomerOrderDTO.Item toItem(OrderItem item) {
        String title = item.getProductTitleSnapshot();
        if (title == null || title.isBlank()) {
            if (item.getBook() != null) {
                title = item.getBook().getTitle();
            } else if (item.getBookPack() != null) {
                title = item.getBookPack().getTitle();
            }
        }
        return new CustomerOrderDTO.Item(
            title,
            item.getQuantity(),
            item.getUnitPrice(),
            item.getTotalPrice(),
            item.getBook() != null ? item.getBook().getId() : null,
            item.getBookPack() != null ? item.getBookPack().getId() : null
        );
    }

    private static long toLong(Number n) {
        return n != null ? n.longValue() : 0L;
    }

    private static Instant toInstant(Number epochMs) {
        return epochMs != null ? Instant.ofEpochMilli(epochMs.longValue()) : null;
    }
}
