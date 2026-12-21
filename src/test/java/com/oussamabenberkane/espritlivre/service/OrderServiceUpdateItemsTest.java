package com.oussamabenberkane.espritlivre.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.oussamabenberkane.espritlivre.config.ApplicationProperties;
import com.oussamabenberkane.espritlivre.domain.Book;
import com.oussamabenberkane.espritlivre.domain.BookPack;
import com.oussamabenberkane.espritlivre.domain.Order;
import com.oussamabenberkane.espritlivre.domain.OrderItem;
import com.oussamabenberkane.espritlivre.domain.enumeration.OrderItemType;
import com.oussamabenberkane.espritlivre.domain.enumeration.OrderStatus;
import com.oussamabenberkane.espritlivre.repository.BookPackRepository;
import com.oussamabenberkane.espritlivre.repository.BookRepository;
import com.oussamabenberkane.espritlivre.repository.OrderRepository;
import com.oussamabenberkane.espritlivre.repository.UserRepository;
import com.oussamabenberkane.espritlivre.service.dto.OrderDTO;
import com.oussamabenberkane.espritlivre.service.dto.OrderItemDTO;
import com.oussamabenberkane.espritlivre.service.mapper.OrderMapper;
import com.oussamabenberkane.espritlivre.service.shipping.ShippingProviderFactory;
import com.oussamabenberkane.espritlivre.web.rest.errors.BadRequestAlertException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Changing the items of an existing order from the admin. Pure Mockito.
 */
@ExtendWith(MockitoExtension.class)
class OrderServiceUpdateItemsTest {

    private static final long ORDER_ID = 10L;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderMapper orderMapper;

    @Mock
    private UniqueIdGeneratorService uniqueIdGeneratorService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private BookRepository bookRepository;

    @Mock
    private BookPackRepository bookPackRepository;

    @Mock
    private MailService mailService;

    @Mock
    private ApplicationProperties applicationProperties;

    @Mock
    private ShippingProviderFactory shippingProviderFactory;

    @Mock
    private OrderStatusEnrichmentService orderStatusEnrichmentService;

    @Mock
    private MetaConversionsApiService metaConversionsApiService;

    private OrderService service;
    private Order order;
    private OrderItem bookItem;
    private OrderItem choicePackItem;

    @BeforeEach
    void setUp() {
        service = new OrderService(
            orderRepository,
            orderMapper,
            uniqueIdGeneratorService,
            userRepository,
            bookRepository,
            bookPackRepository,
            mailService,
            applicationProperties,
            shippingProviderFactory,
            orderStatusEnrichmentService,
            metaConversionsApiService
        );

        bookItem = new OrderItem().id(1L).quantity(1).unitPrice(new BigDecimal("1900")).totalPrice(new BigDecimal("1900"));
        bookItem.setItemType(OrderItemType.BOOK);
        bookItem.setBook(book(322L, "Le rouge et le noir"));

        choicePackItem = new OrderItem().id(2L).quantity(1).unitPrice(new BigDecimal("3600")).totalPrice(new BigDecimal("3600"));
        choicePackItem.setItemType(OrderItemType.PACK);
        choicePackItem.setBookPack(choicePack());
        choicePackItem.setChosenBooks("Ils étaient dix, Mort sur le Nil");

        order = new Order();
        order.setId(ORDER_ID);
        order.setStatus(OrderStatus.PENDING);
        order.setShippingCost(new BigDecimal("750"));
        order.setTotalAmount(new BigDecimal("6250"));
        order.addOrderItem(bookItem);
        order.addOrderItem(choicePackItem);

        lenient().when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));
        lenient().when(orderRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(orderMapper.toDto(any(Order.class))).thenReturn(new OrderDTO());
    }

    @Test
    void changesQuantityAndPrice_andRecomputesTheTotalWithShipping() {
        service.updateItems(ORDER_ID, List.of(line(1L, 2, "1800"), line(2L, 1, "3600")));

        assertThat(bookItem.getQuantity()).isEqualTo(2);
        assertThat(bookItem.getUnitPrice()).isEqualByComparingTo("1800");
        assertThat(bookItem.getTotalPrice()).isEqualByComparingTo("3600");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("7950");
        assertThat(order.getUpdatedAt()).isNotNull();
        verify(orderRepository).save(order);
    }

    @Test
    void keepsTheBooksPicked_whenNoNewPickIsSent() {
        service.updateItems(ORDER_ID, List.of(line(1L, 1, "1900"), line(2L, 2, "3600")));

        assertThat(choicePackItem.getChosenBooks()).isEqualTo("Ils étaient dix, Mort sur le Nil");
    }

    @Test
    void changesTheBooksPicked_whenANewPickIsSent() {
        OrderItemDTO pack = line(2L, 1, "3600");
        pack.setChosenBookIds(List.of(312L, 313L));

        service.updateItems(ORDER_ID, List.of(line(1L, 1, "1900"), pack));

        assertThat(choicePackItem.getChosenBooks()).isEqualTo("Ils étaient dix, Le crime de l'Orient-Express");
    }

    @Test
    void removesTheItemsLeftOut() {
        service.updateItems(ORDER_ID, List.of(line(1L, 1, "1900")));

        assertThat(order.getOrderItems()).containsExactly(bookItem);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("2650");
    }

    @Test
    void addsABookAndAPack() {
        when(bookRepository.findById(400L)).thenReturn(Optional.of(book(400L, "L'Étranger")));
        when(bookPackRepository.findById(38L)).thenReturn(Optional.of(choicePack()));
        OrderItemDTO newBook = line(null, 1, "1000");
        newBook.setItemType(OrderItemType.BOOK);
        newBook.setBookId(400L);
        OrderItemDTO newPack = line(null, 1, "3600");
        newPack.setItemType(OrderItemType.PACK);
        newPack.setBookPackId(38L);
        newPack.setChosenBookIds(List.of(315L));

        service.updateItems(ORDER_ID, List.of(line(1L, 1, "1900"), newBook, newPack));

        Set<OrderItem> items = order.getOrderItems();
        assertThat(items).hasSize(3).contains(bookItem).doesNotContain(choicePackItem);
        assertThat(items).allSatisfy(i -> assertThat(i.getOrder()).isSameAs(order));
        assertThat(items).anySatisfy(i -> {
            assertThat(i.getBook()).isNotNull();
            assertThat(i.getBook().getId()).isEqualTo(400L);
            assertThat(i.getTotalPrice()).isEqualByComparingTo("1000");
        });
        assertThat(items).anySatisfy(i -> {
            assertThat(i.getItemType()).isEqualTo(OrderItemType.PACK);
            assertThat(i.getChosenBooks()).isEqualTo("Mort sur le Nil");
        });
        assertThat(order.getTotalAmount()).isEqualByComparingTo("7250");
    }

    @Test
    void refusesToEmptyAnOrder() {
        assertRefused(List.of());
        assertRefused(null);
    }

    @Test
    void refusesAnItemOfAnotherOrder_orAnUnusableLine() {
        assertRefused(List.of(line(99L, 1, "1900")));
        assertRefused(List.of(line(1L, 1, "1900"), line(1L, 1, "1900")));
        assertRefused(List.of(line(1L, 0, "1900")));
        assertRefused(List.of(line(1L, 1, "-5")));
        assertRefused(List.of(line(1L, 1, null)));
        assertRefused(List.of(line(null, 1, "1900")));
    }

    @Test
    void refusesADeliveredOrder_itsStockIsAlreadyCounted() {
        order.setStatus(OrderStatus.DELIVERED);

        assertRefused(List.of(line(1L, 1, "1900")));
    }

    @Test
    void neverTouchesTheCarrierNorStockNorMeta() {
        service.updateItems(ORDER_ID, List.of(line(1L, 1, "1900")));

        verifyNoInteractions(shippingProviderFactory, metaConversionsApiService, mailService, bookRepository);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
    }

    private void assertRefused(List<OrderItemDTO> items) {
        assertThatThrownBy(() -> service.updateItems(ORDER_ID, items)).isInstanceOf(BadRequestAlertException.class);
        verify(orderRepository, never()).save(any());
        assertThat(order.getOrderItems()).containsExactlyInAnyOrder(bookItem, choicePackItem);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("6250");
        assertThat(bookItem.getQuantity()).isEqualTo(1);
    }

    private static OrderItemDTO line(Long id, int quantity, String unitPrice) {
        OrderItemDTO dto = new OrderItemDTO();
        dto.setId(id);
        dto.setQuantity(quantity);
        dto.setUnitPrice(unitPrice == null ? null : new BigDecimal(unitPrice));
        return dto;
    }

    private static Book book(Long id, String title) {
        Book book = new Book();
        book.setId(id);
        book.setTitle(title);
        return book;
    }

    private static BookPack choicePack() {
        BookPack pack = new BookPack();
        pack.setId(38L);
        pack.setTitle("Pack Agatha Christie – 3 livres au choix");
        pack.setBooks(
            Set.of(book(312L, "Ils étaient dix"), book(313L, "Le crime de l'Orient-Express"), book(315L, "Mort sur le Nil"))
        );
        return pack;
    }
}
