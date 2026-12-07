package com.oussamabenberkane.espritlivre.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oussamabenberkane.espritlivre.domain.Book;
import com.oussamabenberkane.espritlivre.domain.Order;
import com.oussamabenberkane.espritlivre.domain.OrderItem;
import com.oussamabenberkane.espritlivre.domain.enumeration.OrderStatus;
import com.oussamabenberkane.espritlivre.repository.OrderRepository;
import com.oussamabenberkane.espritlivre.repository.OrderRepository.CustomerOrderMatchProjection;
import com.oussamabenberkane.espritlivre.repository.OrderRepository.CustomerOrderStatsProjection;
import com.oussamabenberkane.espritlivre.service.dto.customer.CustomerOrderDTO;
import com.oussamabenberkane.espritlivre.service.dto.customer.CustomerOrderStats;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Attribution of orders to customer accounts: statistics mapping and order history assembly. Pure Mockito.
 */
@ExtendWith(MockitoExtension.class)
class CustomerOrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    private CustomerOrderService service;

    @BeforeEach
    void setUp() {
        service = new CustomerOrderService(orderRepository);
    }

    @Test
    void statsFor_noUsers_doesNotQuery() {
        assertThat(service.statsFor(List.of())).isEmpty();
        verify(orderRepository, never()).findCustomerOrderStats(anyList());
    }

    @Test
    void statsFor_mapsEveryFigure() {
        when(orderRepository.findCustomerOrderStats(List.of("u1", "u2"))).thenReturn(List.of(stats("u1")));

        Map<String, CustomerOrderStats> result = service.statsFor(List.of("u1", "u2"));

        assertThat(result).containsOnlyKeys("u1");
        CustomerOrderStats s = result.get("u1");
        assertThat(s.orderCount()).isEqualTo(3);
        assertThat(s.deliveredCount()).isEqualTo(2);
        assertThat(s.inProgressCount()).isEqualTo(1);
        assertThat(s.cancelledCount()).isEqualTo(1);
        assertThat(s.totalSpent()).isEqualByComparingTo("7860");
        assertThat(s.inProgressAmount()).isEqualByComparingTo("3750");
        assertThat(s.firstOrderAt()).isEqualTo(Instant.ofEpochMilli(1_000L));
        assertThat(s.lastOrderAt()).isEqualTo(Instant.ofEpochMilli(2_000L));
    }

    @Test
    void ordersOf_keepsMatchOrderAndRule_andNamesItems() {
        when(orderRepository.findCustomerOrderMatches(List.of("u1"), CustomerOrderService.MAX_ORDERS)).thenReturn(
            List.of(match(20L, "PHONE"), match(10L, "ACCOUNT"))
        );
        Order older = order(10L, "EL-10", OrderStatus.DELIVERED).addOrderItem(
            new OrderItem().id(1L).quantity(2).book(new Book().id(5L).title("L'Étranger"))
        );
        Order newer = order(20L, "EL-20", OrderStatus.PENDING).addOrderItem(new OrderItem().id(2L).quantity(1).productTitleSnapshot("Pack Camus"));
        when(orderRepository.findAllWithItemsByIdIn(eq(List.of(20L, 10L)))).thenReturn(List.of(older, newer));

        List<CustomerOrderDTO> orders = service.ordersOf("u1");

        assertThat(orders).extracting(CustomerOrderDTO::uniqueId).containsExactly("EL-20", "EL-10");
        assertThat(orders).extracting(CustomerOrderDTO::matchedBy).containsExactly("PHONE", "ACCOUNT");
        assertThat(orders.get(0).status()).isEqualTo("PENDING");
        assertThat(orders.get(0).items()).extracting(CustomerOrderDTO.Item::title).containsExactly("Pack Camus");
        CustomerOrderDTO.Item book = orders.get(1).items().get(0);
        assertThat(book.title()).isEqualTo("L'Étranger");
        assertThat(book.bookId()).isEqualTo(5L);
        assertThat(book.quantity()).isEqualTo(2);
    }

    @Test
    void ordersOf_noMatch_emptyWithoutLoadingOrders() {
        when(orderRepository.findCustomerOrderMatches(List.of("u1"), CustomerOrderService.MAX_ORDERS)).thenReturn(List.of());

        assertThat(service.ordersOf("u1")).isEmpty();
        verify(orderRepository, never()).findAllWithItemsByIdIn(anyList());
    }

    private static Order order(Long id, String uniqueId, OrderStatus status) {
        return new Order()
            .id(id)
            .uniqueId(uniqueId)
            .status(status)
            .totalAmount(new BigDecimal("1000"))
            .createdAt(ZonedDateTime.of(2026, 12, 1, 10, 0, 0, 0, ZoneOffset.UTC));
    }

    private static CustomerOrderMatchProjection match(Long orderId, String rule) {
        return new CustomerOrderMatchProjection() {
            @Override
            public Number getOrderId() {
                return orderId;
            }

            @Override
            public String getMatchedBy() {
                return rule;
            }
        };
    }

    private static CustomerOrderStatsProjection stats(String userId) {
        return new CustomerOrderStatsProjection() {
            @Override
            public String getUserId() {
                return userId;
            }

            @Override
            public Number getOrderCount() {
                return 3L;
            }

            @Override
            public Number getDeliveredCount() {
                return 2L;
            }

            @Override
            public Number getInProgressCount() {
                return 1L;
            }

            @Override
            public Number getCancelledCount() {
                return 1L;
            }

            @Override
            public BigDecimal getTotalSpent() {
                return new BigDecimal("7860");
            }

            @Override
            public BigDecimal getInProgressAmount() {
                return new BigDecimal("3750");
            }

            @Override
            public Number getFirstOrderAtMs() {
                return 1_000L;
            }

            @Override
            public Number getLastOrderAtMs() {
                return 2_000L;
            }
        };
    }
}
