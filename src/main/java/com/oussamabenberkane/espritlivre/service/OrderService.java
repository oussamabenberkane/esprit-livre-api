package com.oussamabenberkane.espritlivre.service;

import com.oussamabenberkane.espritlivre.config.ApplicationProperties;
import com.oussamabenberkane.espritlivre.domain.Book;
import com.oussamabenberkane.espritlivre.domain.BookPack;
import com.oussamabenberkane.espritlivre.domain.Order;
import com.oussamabenberkane.espritlivre.domain.OrderItem;
import com.oussamabenberkane.espritlivre.domain.User;
import com.oussamabenberkane.espritlivre.domain.enumeration.OrderItemType;
import com.oussamabenberkane.espritlivre.domain.enumeration.OrderStatus;
import com.oussamabenberkane.espritlivre.domain.enumeration.ShippingMethod;
import com.oussamabenberkane.espritlivre.domain.enumeration.ShippingProvider;
import com.oussamabenberkane.espritlivre.repository.BookPackRepository;
import com.oussamabenberkane.espritlivre.repository.BookRepository;
import com.oussamabenberkane.espritlivre.repository.OrderRepository;
import com.oussamabenberkane.espritlivre.repository.UserRepository;
import com.oussamabenberkane.espritlivre.security.AuthoritiesConstants;
import com.oussamabenberkane.espritlivre.security.SecurityUtils;
import com.oussamabenberkane.espritlivre.service.dto.OrderDTO;
import com.oussamabenberkane.espritlivre.service.dto.OrderItemDTO;
import com.oussamabenberkane.espritlivre.service.dto.OrderPageResponse;
import com.oussamabenberkane.espritlivre.service.dto.shipping.ShippingResult;
import com.oussamabenberkane.espritlivre.service.mapper.OrderMapper;
import com.oussamabenberkane.espritlivre.service.shipping.ShippingProviderFactory;
import com.oussamabenberkane.espritlivre.service.shipping.ShippingProviderService;
import com.oussamabenberkane.espritlivre.service.specs.OrderSpecifications;
import com.oussamabenberkane.espritlivre.web.rest.errors.BadRequestAlertException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.hibernate.annotations.BatchSize;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Service Implementation for managing {@link com.oussamabenberkane.espritlivre.domain.Order}.
 */
@Service
@Transactional
public class OrderService {

    private static final Logger LOG = LoggerFactory.getLogger(OrderService.class);
    private static final String ANONYMOUS_USER = "anonymousUser";

    private final OrderRepository orderRepository;

    private final OrderMapper orderMapper;

    private final UniqueIdGeneratorService uniqueIdGeneratorService;

    private final UserRepository userRepository;

    private final BookRepository bookRepository;

    private final BookPackRepository bookPackRepository;

    private final MailService mailService;

    private final ApplicationProperties applicationProperties;

    private final ShippingProviderFactory shippingProviderFactory;

    private final OrderStatusEnrichmentService orderStatusEnrichmentService;

    private final MetaConversionsApiService metaConversionsApiService;

    public OrderService(
        OrderRepository orderRepository,
        OrderMapper orderMapper,
        UniqueIdGeneratorService uniqueIdGeneratorService,
        UserRepository userRepository,
        BookRepository bookRepository,
        BookPackRepository bookPackRepository,
        MailService mailService,
        ApplicationProperties applicationProperties,
        ShippingProviderFactory shippingProviderFactory,
        OrderStatusEnrichmentService orderStatusEnrichmentService,
        MetaConversionsApiService metaConversionsApiService
    ) {
        this.orderRepository = orderRepository;
        this.orderMapper = orderMapper;
        this.uniqueIdGeneratorService = uniqueIdGeneratorService;
        this.userRepository = userRepository;
        this.bookRepository = bookRepository;
        this.bookPackRepository = bookPackRepository;
        this.mailService = mailService;
        this.applicationProperties = applicationProperties;
        this.shippingProviderFactory = shippingProviderFactory;
        this.orderStatusEnrichmentService = orderStatusEnrichmentService;
        this.metaConversionsApiService = metaConversionsApiService;
    }

    /**
     * Create a new order.
     * Auto-sets: uniqueId, status (PENDING), createdAt, createdBy, user (if authenticated).
     * Validates: required fields (phone, city, wilaya).
     * Supports: individual books, book packs, or mixed orders.
     * Uses user profile data as fallback for: fullName, phone, email, city, wilaya.
     * Admin-specific: Admins can specify a userId in the orderDTO to create orders for specific users.
     *
     * @param orderDTO the entity to create.
     * @return the persisted entity.
     */
    public OrderDTO create(OrderDTO orderDTO) {
        return create(orderDTO, null);
    }

    /**
     * Create an order, remembering the storefront visitor id (X-Visitor-Id) so later
     * analysis can link the order to the searches that preceded it.
     */
    public OrderDTO create(OrderDTO orderDTO, String visitorId) {
        LOG.debug("Request to create Order : {}", orderDTO);

        Order order = new Order();

        // Auto-set: uniqueId, status, timestamps
        order.setUniqueId(uniqueIdGeneratorService.generateOrderUniqueId());
        order.setStatus(OrderStatus.PENDING);
        order.setCreatedAt(ZonedDateTime.now());
        if (StringUtils.hasText(visitorId)) {
            String trimmed = visitorId.trim();
            order.setVisitorId(trimmed.length() <= 64 ? trimmed : trimmed.substring(0, 64));
        }

        // Handle user assignment
        String currentUserLogin = SecurityUtils.getCurrentUserLogin().orElseThrow();
        boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
        User user = null;

        // If admin and userId is specified in DTO, use that user
        if (isAdmin && orderDTO.getUser() != null && orderDTO.getUser().getId() != null) {
            user = userRepository.findById(orderDTO.getUser().getId())
                .orElseThrow(() -> new BadRequestAlertException("Specified user not found", "order", "usernotfound"));
            order.setUser(user);
            order.setCreatedBy(currentUserLogin + " (admin)");
            LOG.debug("Admin creating order for user: {}", user.getLogin());
        }
        // Otherwise, use current authenticated user or guest
        else if (currentUserLogin.equals(ANONYMOUS_USER)) {
            order.setCreatedBy("guest");
        } else {
            user = userRepository.findOneByLogin(currentUserLogin)
                .orElseThrow(() -> new BadRequestAlertException("User not found", "order", "usernotfound"));
            order.setUser(user);
            order.setCreatedBy(currentUserLogin);
        }

        // Customer details priority logic: use provided values, fallback to user profile
        order.setFullName(getValueOrUserFallback(orderDTO.getFullName(), user != null ? user.getFirstName() + " " + user.getLastName() : null));
        order.setPhone(getValueOrUserFallback(orderDTO.getPhone(), user != null ? user.getPhone() : null));
        order.setEmail(getValueOrUserFallback(orderDTO.getEmail(), user != null ? user.getEmail() : null));
        order.setCity(getValueOrUserFallback(orderDTO.getCity(), user != null ? user.getCity() : null));
        order.setWilaya(getValueOrUserFallback(orderDTO.getWilaya(), user != null ? user.getWilaya() : null));
        order.setStreetAddress(orderDTO.getStreetAddress());
        order.setPostalCode(orderDTO.getPostalCode());

        // Validate required fields
        if (!StringUtils.hasText(order.getPhone())) {
            throw new BadRequestAlertException("Phone is required", "order", "phonerequired");
        }
        if (order.getShippingProvider() == ShippingProvider.YALIDINE && !StringUtils.hasText(order.getCity())) {
            throw new BadRequestAlertException("City (commune) is required for Yalidine delivery", "order", "cityrequired");
        }

        // Shipping and pricing info
        order.setShippingMethod(orderDTO.getShippingMethod());
        order.setShippingProvider(orderDTO.getShippingProvider());
        order.setShippingCost(orderDTO.getShippingCost());
        order.setTotalAmount(orderDTO.getTotalAmount());

        // Delivery fee audit info
        order.setDeliveryFeeMethod(orderDTO.getDeliveryFeeMethod());
        order.setDeliveryFeeProvider(orderDTO.getDeliveryFeeProvider());

        // Relay point (stop desk) info
        order.setIsStopDesk(orderDTO.getIsStopDesk());
        order.setStopDeskId(orderDTO.getStopDeskId());

        // Traffic source / order origin
        order.setOrderOrigin(orderDTO.getOrderOrigin());

        // Process order items - supports both books and book packs
        Set<OrderItem> orderItems = new HashSet<>();
        if (orderDTO.getOrderItems() != null && !orderDTO.getOrderItems().isEmpty()) {
            for (OrderItemDTO itemDTO : orderDTO.getOrderItems()) {
                OrderItem orderItem = new OrderItem();
                orderItem.setItemType(itemDTO.getItemType());
                orderItem.setQuantity(itemDTO.getQuantity());
                orderItem.setUnitPrice(itemDTO.getUnitPrice());
                orderItem.setTotalPrice(itemDTO.getTotalPrice());
                orderItem.setOrder(order);

                attachProduct(orderItem, itemDTO);

                orderItems.add(orderItem);
            }
        }
        order.setOrderItems(orderItems);

        order = orderRepository.save(order);
        OrderDTO savedOrderDTO = orderMapper.toDto(order);

        // Send admin notification email
        try {
            String adminPanelUrl = applicationProperties.getAdminPanelUrl() + "/orders/" + savedOrderDTO.getId();
            mailService.sendNewOrderNotificationToAdmin(savedOrderDTO, adminPanelUrl);
            LOG.debug("Admin notification email queued for order: {}", savedOrderDTO.getUniqueId());
        } catch (Exception e) {
            LOG.error("Failed to send admin notification email for order: {}. Error: {}", savedOrderDTO.getUniqueId(), e.getMessage(), e);
        }

        // Send server-side Purchase event to Meta Conversions API (async, non-blocking)
        try {
            List<String> contentIds = order.getOrderItems().stream()
                .map(item -> item.getBook() != null
                    ? String.valueOf(item.getBook().getId())
                    : "pack-" + item.getBookPack().getId())
                .collect(java.util.stream.Collectors.toList());
            int numItems = order.getOrderItems().stream()
                .mapToInt(OrderItem::getQuantity)
                .sum();
            // Names: prefer the linked account, but most COD orders are guest orders
            // (no user) — fall back to splitting the collected full name so fn/ln
            // reach Meta on every purchase, not only for logged-in buyers.
            String capiFirstName = order.getUser() != null ? order.getUser().getFirstName() : null;
            String capiLastName = order.getUser() != null ? order.getUser().getLastName() : null;
            if (!StringUtils.hasText(capiFirstName) && StringUtils.hasText(order.getFullName())) {
                String[] nameParts = order.getFullName().trim().split("\\s+", 2);
                capiFirstName = nameParts[0];
                capiLastName = nameParts.length > 1 ? nameParts[1] : null;
            }
            metaConversionsApiService.sendPurchaseEvent(
                savedOrderDTO.getUniqueId(),
                savedOrderDTO.getTotalAmount(),
                numItems,
                contentIds,
                order.getPhone(),
                order.getEmail(),
                capiFirstName,
                capiLastName,
                order.getCity(),
                order.getWilaya(),
                order.getPostalCode(),
                orderDTO.getEventSourceUrl(),
                orderDTO.getFbc(),
                orderDTO.getFbp(),
                orderDTO.getExternalId()
            );
        } catch (Exception e) {
            LOG.error("Failed to send Meta CAPI event for order: {}", savedOrderDTO.getUniqueId(), e);
        }

        return savedOrderDTO;
    }

    /**
     * Attach to a new order item the book or the pack it is for.
     */
    private void attachProduct(OrderItem orderItem, OrderItemDTO itemDTO) {
        // Handle individual book items
        if (itemDTO.getItemType() == OrderItemType.BOOK && itemDTO.getBookId() != null) {
            Book book = bookRepository.findById(itemDTO.getBookId())
                .orElseThrow(() -> new BadRequestAlertException("Book not found", "orderItem", "booknotfound"));

            // Stock availability warning (non-blocking)
            if (book.getStockQuantity() == null || book.getStockQuantity() < itemDTO.getQuantity()) {
                LOG.warn("Order created with insufficient stock for book: {} (ID: {}). Available: {}, Requested: {}",
                    book.getTitle(), book.getId(), book.getStockQuantity(), itemDTO.getQuantity());
            }

            orderItem.setBook(book);
        }
        // Handle book pack items
        else if (itemDTO.getItemType() == OrderItemType.PACK && itemDTO.getBookPackId() != null) {
            BookPack bookPack = bookPackRepository.findById(itemDTO.getBookPackId())
                .orElseThrow(() -> new BadRequestAlertException("Book pack not found", "orderItem", "bookpacknotfound"));

            orderItem.setBookPack(bookPack);
            orderItem.setChosenBooks(chosenBookTitles(bookPack, itemDTO.getChosenBookIds()));
        }
        else {
            throw new BadRequestAlertException("Invalid order item: must specify either bookId (for BOOK type) or bookPackId (for PACK type)", "orderItem", "invaliditem");
        }
    }

    /**
     * Titles of the books a customer picked in a pack "N books of your choice", in the order picked, comma-separated.
     * Only books of that pack count, each once; null when nothing valid was picked (an ordinary pack).
     */
    private String chosenBookTitles(BookPack bookPack, List<Long> chosenBookIds) {
        if (chosenBookIds == null || chosenBookIds.isEmpty()) {
            return null;
        }
        java.util.Map<Long, String> titles = new java.util.HashMap<>();
        for (Book book : bookPack.getBooks()) {
            titles.put(book.getId(), book.getTitle());
        }
        String joined = chosenBookIds
            .stream()
            .distinct()
            .filter(titles::containsKey)
            .map(id -> titles.get(id).replace("*", "").trim())
            .collect(java.util.stream.Collectors.joining(", "));
        if (joined.isEmpty()) {
            return null;
        }
        return joined.length() > 1000 ? joined.substring(0, 1000) : joined;
    }

    private String getValueOrUserFallback(String providedValue, String userValue) {
        return StringUtils.hasText(providedValue) ? providedValue : userValue;
    }

    private Specification<Order> buildOrderSpecification(
        String search,
        OrderStatus status,
        ZonedDateTime dateFrom,
        ZonedDateTime dateTo,
        BigDecimal minAmount,
        BigDecimal maxAmount
    ) {
        Specification<Order> spec = Specification.where(OrderSpecifications.activeOnly());

        if (StringUtils.hasText(search)) {
            spec = spec.and(OrderSpecifications.searchByText(search));
        }

        if (status != null) {
            spec = spec.and(OrderSpecifications.hasStatus(status));
        }

        if (dateFrom != null || dateTo != null) {
            spec = spec.and(OrderSpecifications.createdBetween(dateFrom, dateTo));
        }

        if (minAmount != null || maxAmount != null) {
            spec = spec.and(OrderSpecifications.totalAmountBetween(minAmount, maxAmount));
        }

        return spec;
    }

    /**
     * Update an order (Admin only).
     * Updates customer details, shipping fields, and status.
     * Status change side effects are preserved:
     *   - Auto-decrements book stock when status changes to DELIVERED.
     *   - Auto-restores book stock when status changes from DELIVERED to another status.
     *   - Auto-creates shipping parcel when status changes to CONFIRMED (if shipping provider is set).
     *
     * @param orderId the id of the order to update.
     * @param orderDTO the DTO containing the fields to update.
     * @return the updated order as DTO.
     */
    public OrderDTO update(Long orderId, OrderDTO orderDTO) {
        LOG.debug("Request to update Order: {}", orderId);

        Order existingOrder = orderRepository.findById(orderId)
            .orElseThrow(() -> new BadRequestAlertException("Order not found", "order", "ordernotfound"));

        // Update customer details
        if (orderDTO.getFullName() != null) existingOrder.setFullName(orderDTO.getFullName());
        if (orderDTO.getPhone() != null) existingOrder.setPhone(orderDTO.getPhone());
        if (orderDTO.getEmail() != null) existingOrder.setEmail(orderDTO.getEmail());
        if (orderDTO.getWilaya() != null) existingOrder.setWilaya(orderDTO.getWilaya());
        if (orderDTO.getCity() != null) existingOrder.setCity(orderDTO.getCity());
        if (orderDTO.getStreetAddress() != null) existingOrder.setStreetAddress(orderDTO.getStreetAddress());

        // Update shipping details
        if (orderDTO.getShippingMethod() != null) {
            existingOrder.setShippingMethod(orderDTO.getShippingMethod());
            // Derive isStopDesk from shippingMethod — SHIPPING_PROVIDER means stop-desk/relay point.
            // The admin app does not override isStopDesk explicitly; it sends the old DB value via
            // the ...fullOrder spread, so we must not trust it. shippingMethod is authoritative.
            boolean isStopDesk = orderDTO.getShippingMethod() == ShippingMethod.SHIPPING_PROVIDER;
            existingOrder.setIsStopDesk(isStopDesk);
            existingOrder.setStopDeskId(isStopDesk ? orderDTO.getStopDeskId() : null);
        }
        if (orderDTO.getShippingProvider() != null) existingOrder.setShippingProvider(orderDTO.getShippingProvider());
        if (orderDTO.getOrderOrigin() != null) existingOrder.setOrderOrigin(orderDTO.getOrderOrigin());
        if (orderDTO.getShippingCost() != null) {
            existingOrder.setShippingCost(orderDTO.getShippingCost());
            // Recalculate totalAmount so it stays consistent with the updated shipping cost.
            // The admin app sends the old totalAmount from the DB (via ...fullOrder spread),
            // so we must recompute it here: items subtotal + new shipping cost.
            BigDecimal itemsTotal = existingOrder.getOrderItems().stream()
                .map(item -> item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
            existingOrder.setTotalAmount(itemsTotal.add(orderDTO.getShippingCost()));
        }

        existingOrder.setUpdatedAt(ZonedDateTime.now());

        // Apply status change with side effects if status is provided and different
        String shippingError = null;
        if (orderDTO.getStatus() != null) {
            OrderStatus oldStatus = existingOrder.getStatus();
            OrderStatus newStatus = orderDTO.getStatus();

            existingOrder.setStatus(newStatus);

            if (newStatus == OrderStatus.CONFIRMED &&
                existingOrder.getShippingProvider() != null &&
                existingOrder.getTrackingNumber() == null) {
                shippingError = createShippingParcel(existingOrder);
            }

            if (newStatus == OrderStatus.DELIVERED && oldStatus != OrderStatus.DELIVERED) {
                LOG.debug("Order status changed to DELIVERED, decrementing stock for order items");
                decrementStockForOrder(existingOrder);
            } else if (oldStatus == OrderStatus.DELIVERED && newStatus != OrderStatus.DELIVERED) {
                LOG.debug("Order status changed from DELIVERED, restoring stock for order items");
                restoreStockForOrder(existingOrder);
            }
        }

        existingOrder = orderRepository.save(existingOrder);
        OrderDTO dto = orderMapper.toDto(existingOrder);
        dto.setShippingProviderError(shippingError);
        return dto;
    }

    /**
     * Replace the items of an order (Admin only) with the given list, then recompute the total (items + shipping cost).
     * A line with an id keeps its book or pack and takes the new quantity, unit price and, for a pack "N books of your
     * choice", the new pick if one is sent. A line without id is added. Items left out of the list are removed.
     * Nothing else changes: not the status, not the stock, and not a parcel already created at the carrier.
     * Refused once the order is delivered, because its stock has been counted with the current items.
     *
     * @param orderId the id of the order to update.
     * @param lines every item the order must have from now on.
     * @return the updated order as DTO.
     */
    public OrderDTO updateItems(Long orderId, List<OrderItemDTO> lines) {
        LOG.debug("Request to update the items of Order: {}", orderId);

        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new BadRequestAlertException("Order not found", "order", "ordernotfound"));
        if (order.getStatus() == OrderStatus.DELIVERED) {
            throw new BadRequestAlertException("The items of a delivered order cannot be changed", "order", "orderdelivered");
        }
        if (lines == null || lines.isEmpty()) {
            throw new BadRequestAlertException("An order needs at least one item", "order", "noitems");
        }

        // Check every line and build the new items before changing anything on the order
        Map<Long, OrderItem> leftOut = new HashMap<>();
        order.getOrderItems().forEach(item -> leftOut.put(item.getId(), item));
        Map<OrderItemDTO, OrderItem> itemByLine = new IdentityHashMap<>();
        for (OrderItemDTO line : lines) {
            if (line.getQuantity() == null || line.getQuantity() < 1 || line.getUnitPrice() == null || line.getUnitPrice().signum() < 0) {
                throw new BadRequestAlertException("Invalid quantity or price", "orderItem", "invaliditem");
            }
            OrderItem item;
            if (line.getId() != null) {
                item = leftOut.remove(line.getId());
                if (item == null) {
                    throw new BadRequestAlertException("Item not found in this order", "orderItem", "itemnotfound");
                }
            } else {
                item = new OrderItem();
                item.setItemType(line.getItemType());
                attachProduct(item, line);
            }
            itemByLine.put(line, item);
        }

        leftOut.values().forEach(order::removeOrderItem);
        BigDecimal itemsTotal = BigDecimal.ZERO;
        for (OrderItemDTO line : lines) {
            OrderItem item = itemByLine.get(line);
            BigDecimal lineTotal = line.getUnitPrice().multiply(BigDecimal.valueOf(line.getQuantity()));
            item.setQuantity(line.getQuantity());
            item.setUnitPrice(line.getUnitPrice());
            item.setTotalPrice(lineTotal);
            if (line.getId() == null) {
                order.addOrderItem(item);
            } else if (item.getBookPack() != null && line.getChosenBookIds() != null && !line.getChosenBookIds().isEmpty()) {
                item.setChosenBooks(chosenBookTitles(item.getBookPack(), line.getChosenBookIds()));
            }
            itemsTotal = itemsTotal.add(lineTotal);
        }

        BigDecimal shippingCost = order.getShippingCost() != null ? order.getShippingCost() : BigDecimal.ZERO;
        order.setTotalAmount(itemsTotal.add(shippingCost));
        order.setUpdatedAt(ZonedDateTime.now());

        return orderMapper.toDto(orderRepository.save(order));
    }

    /**
     * Update order status only (Admin only).
     * All other fields remain unchanged.
     * Auto-decrements book stock when status changes to DELIVERED.
     * Auto-restores book stock when status changes from DELIVERED to another status.
     * Auto-creates shipping parcel when status changes to CONFIRMED (if shipping provider is set).
     *
     * @param orderId the id of the order to update.
     * @param newStatus the new status to set.
     * @return the updated order as DTO.
     */
    public OrderDTO updateStatus(Long orderId, OrderStatus newStatus) {
        LOG.debug("Request to update Order status: {} to {}", orderId, newStatus);

        // Fetch existing order
        Order existingOrder = orderRepository.findById(orderId)
            .orElseThrow(() -> new BadRequestAlertException("Order not found", "order", "ordernotfound"));

        OrderStatus oldStatus = existingOrder.getStatus();

        // Only update status and timestamp
        existingOrder.setStatus(newStatus);
        existingOrder.setUpdatedAt(ZonedDateTime.now());

        // Shipping provider integration: create parcel when confirming order.
        // Retry if no tracking number yet — handles the case where a previous attempt was
        // rejected by Yalidine (e.g. invalid commune name) and the admin has since corrected
        // the order details before re-confirming.
        String shippingError = null;
        if (newStatus == OrderStatus.CONFIRMED &&
            existingOrder.getShippingProvider() != null &&
            existingOrder.getTrackingNumber() == null) {
            shippingError = createShippingParcel(existingOrder);
        }

        // Stock management: decrement when changing to DELIVERED, restore when changing from DELIVERED
        if (newStatus == OrderStatus.DELIVERED && oldStatus != OrderStatus.DELIVERED) {
            LOG.debug("Order status changed to DELIVERED, decrementing stock for order items");
            decrementStockForOrder(existingOrder);
        } else if (oldStatus == OrderStatus.DELIVERED && newStatus != OrderStatus.DELIVERED) {
            LOG.debug("Order status changed from DELIVERED, restoring stock for order items");
            restoreStockForOrder(existingOrder);
        }

        existingOrder = orderRepository.save(existingOrder);
        OrderDTO dto = orderMapper.toDto(existingOrder);
        dto.setShippingProviderError(shippingError);
        return dto;
    }

    /**
     * Create a shipping parcel with the configured shipping provider.
     * This method does not throw exceptions - it logs errors and returns them for display.
     *
     * @param order the order to create a parcel for
     * @return error message if failed, null if successful
     */
    private String createShippingParcel(Order order) {
        try {
            var serviceOpt = shippingProviderFactory.getService(order.getShippingProvider());
            if (serviceOpt.isEmpty()) {
                LOG.warn("No shipping provider service available for: {}", order.getShippingProvider());
                return "Shipping provider not configured: " + order.getShippingProvider();
            }

            ShippingProviderService service = serviceOpt.orElseThrow();
            ShippingResult result = service.createParcel(order);

            if (result.success()) {
                order.setProviderOrderId(result.trackingNumber());
                order.setTrackingNumber(result.trackingNumber());
                order.setShippingLabelUrl(result.labelUrl());
                LOG.info("Shipping parcel created for order {}: tracking={}",
                    order.getUniqueId(), result.trackingNumber());
                return null; // No error
            } else {
                LOG.error("Failed to create shipping parcel for order {}: {}",
                    order.getUniqueId(), result.errorMessage());
                return result.errorMessage();
            }
        } catch (Exception e) {
            LOG.error("Exception creating shipping parcel for order {}", order.getUniqueId(), e);
            return "Failed to create shipping parcel: " + e.getMessage();
        }
    }

    /**
     * Decrement stock for all items in an order.
     * Handles both individual books and book packs.
     */
    private void decrementStockForOrder(Order order) {
        for (OrderItem item : order.getOrderItems()) {
            if (item.getItemType() == OrderItemType.BOOK && item.getBook() != null) {
                // Handle individual book stock
                int updated = bookRepository.decrementStock(item.getBook().getId(), item.getQuantity());
                if (updated == 0) {
                    LOG.warn("Insufficient stock for book {} during order delivery. Required: {}",
                        item.getBook().getId(), item.getQuantity());
                } else {
                    LOG.debug("Decremented stock for book {} by {}", item.getBook().getId(), item.getQuantity());
                }
            } else if (item.getItemType() == OrderItemType.PACK && item.getBookPack() != null) {
                // Handle book pack - decrement stock for all books in the pack
                BookPack bookPack = bookPackRepository.findOneWithEagerRelationships(item.getBookPack().getId())
                    .orElse(item.getBookPack());
                LOG.debug("Decrementing stock for book pack: {} (contains {} books)",
                    bookPack.getTitle(), bookPack.getBooks().size());
                for (Book book : bookPack.getBooks()) {
                    int updated = bookRepository.decrementStock(book.getId(), item.getQuantity());
                    if (updated == 0) {
                        LOG.warn("Insufficient stock for book {} (from pack {}) during order delivery. Required: {}",
                            book.getId(), bookPack.getTitle(), item.getQuantity());
                    } else {
                        LOG.debug("Decremented stock for book {} (from pack {}) by {}",
                            book.getId(), bookPack.getTitle(), item.getQuantity());
                    }
                }
            }
        }
    }

    /**
     * Restore stock for all items in an order.
     * Handles both individual books and book packs.
     */
    private void restoreStockForOrder(Order order) {
        for (OrderItem item : order.getOrderItems()) {
            if (item.getItemType() == OrderItemType.BOOK && item.getBook() != null) {
                // Restore individual book stock
                bookRepository.incrementStock(item.getBook().getId(), item.getQuantity());
                LOG.debug("Restored stock for book {} by {}", item.getBook().getId(), item.getQuantity());
            } else if (item.getItemType() == OrderItemType.PACK && item.getBookPack() != null) {
                // Restore stock for all books in the pack
                BookPack bookPack = bookPackRepository.findOneWithEagerRelationships(item.getBookPack().getId())
                    .orElse(item.getBookPack());
                LOG.debug("Restoring stock for book pack: {} (contains {} books)",
                    bookPack.getTitle(), bookPack.getBooks().size());
                for (Book book : bookPack.getBooks()) {
                    bookRepository.incrementStock(book.getId(), item.getQuantity());
                    LOG.debug("Restored stock for book {} (from pack {}) by {}",
                        book.getId(), bookPack.getTitle(), item.getQuantity());
                }
            }
        }
    }

    /**
     * Get all the orders with optional filtering.
     *
     * @param pageable the pagination information.
     * @param search the search term (searches in order ID, customer name, email, phone).
     * @param status the order status filter.
     * @param dateFrom the start date filter.
     * @param dateTo the end date filter.
     * @param minAmount the minimum total amount filter.
     * @param maxAmount the maximum total amount filter.
     * @return the list of entities.
     */
    @Transactional(readOnly = true)
    public OrderPageResponse findAll(
        Pageable pageable,
        String search,
        OrderStatus status,
        ZonedDateTime dateFrom,
        ZonedDateTime dateTo,
        BigDecimal minAmount,
        BigDecimal maxAmount
    ) {
        LOG.debug("Request to get all Orders with filters - search: {}, status: {}, dateRange: [{}, {}], amountRange: [{}, {}]",
            search, status, dateFrom, dateTo, minAmount, maxAmount);

        Specification<Order> spec = buildOrderSpecification(search, status, dateFrom, dateTo, minAmount, maxAmount);
        Page<OrderDTO> orders = orderRepository.findAll(spec, pageable).map(orderMapper::toDto);

        // Enrich with live status from shipping providers
        return orderStatusEnrichmentService.enrichWithLiveStatus(orders);
    }

    /**
     * Get all orders for current user with optional filtering.
     *
     * @param pageable the pagination information.
     * @param search the search term (searches in order ID, customer name, email, phone).
     * @param status the order status filter.
     * @param dateFrom the start date filter.
     * @param dateTo the end date filter.
     * @param minAmount the minimum total amount filter.
     * @param maxAmount the maximum total amount filter.
     * @return the list of entities.
     */
    @Transactional(readOnly = true)
    public OrderPageResponse findAllForCurrentUser(
        Pageable pageable,
        String search,
        OrderStatus status,
        ZonedDateTime dateFrom,
        ZonedDateTime dateTo,
        BigDecimal minAmount,
        BigDecimal maxAmount
    ) {
        LOG.debug("Request to get orders for current user with filters - search: {}", search);

        Specification<Order> spec = buildOrderSpecification(search, status, dateFrom, dateTo, minAmount, maxAmount);
        Page<OrderDTO> orders = orderRepository.findByCurrentUser(spec, pageable).map(orderMapper::toDto);

        // Enrich with live status from shipping providers
        return orderStatusEnrichmentService.enrichWithLiveStatus(orders);
    }

    /**
     * Get all the orders with eager load of many-to-many relationships.
     *
     * @return the list of entities.
     */
    public Page<OrderDTO> findAllWithEagerRelationships(Pageable pageable) {
        return orderRepository.findAllWithEagerRelationships(pageable).map(orderMapper::toDto);
    }

    /**
     * Get one order by id.
     * For regular users, only returns their own orders.
     * For admins, returns any order.
     *
     * @param id the id of the entity.
     * @return the entity.
     */
    @Transactional(readOnly = true)
    public Optional<OrderDTO> findOne(Long id) {
        LOG.debug("Request to get Order : {}", id);

        // Check if user is admin
        boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);

        if (isAdmin) {
            return orderRepository.findOneWithEagerRelationships(id).map(orderMapper::toDto);
        } else {
            // Regular user: only return if order belongs to them
            return orderRepository.findOneByIdAndCurrentUser(id).map(orderMapper::toDto);
        }
    }

    /**
     * Soft delete the order by id (sets active = false, deletedAt and deletedBy).
     * OrderItems are cascade deleted due to orphanRemoval=true.
     *
     * @param id the id of the entity.
     */
    public void delete(Long id) {
        LOG.debug("Request to soft delete Order : {}", id);
        orderRepository.findById(id).ifPresent(order -> {
            order.setActive(false);
            order.setDeletedAt(Instant.now());
            SecurityUtils.getCurrentUserLogin().ifPresent(order::setDeletedBy);
            order.setUpdatedAt(ZonedDateTime.now());
            orderRepository.save(order);
        });
    }

    /**
     * Hard delete the order by id (permanently removes from database).
     * WARNING: This cannot be undone. Only use after cleanup job.
     *
     * @param id the id of the entity.
     */
    public void deleteForever(Long id) {
        LOG.debug("Request to hard delete Order : {}", id);
        orderRepository.deleteById(id);
    }

    /**
     * Normalize phone number to E.164 format for Algeria.
     * Handles two formats: "0555123456" and "+213555123456".
     *
     * @param phone the phone number to normalize
     * @return normalized phone number in format +213XXXXXXXXX, or null if input is null
     */
    public static String normalizePhoneNumber(String phone) {
        if (phone == null) {
            return null;
        }

        // Remove all whitespace, dashes, parentheses
        String normalized = phone.replaceAll("[\\s\\-()]", "");

        // Handle two formats:
        // "0555123456" -> "+213555123456"
        // "+213555123456" -> "+213555123456"
        if (normalized.startsWith("0") && normalized.length() == 10) {
            return "+213" + normalized.substring(1);
        } else if (normalized.startsWith("+213")) {
            return normalized;
        }

        // Return as-is if doesn't match expected formats
        return normalized;
    }

    /**
     * Synchronously link guest orders to a user based on matching phone number.
     * Called when user updates their profile with a phone number.
     * Finds all orders with no userId but matching phone number and links them to the user.
     *
     * @param userId the ID of the user to link orders to
     * @param phoneNumber the phone number to match against guest orders
     * @return the number of orders that were linked
     */
    public int linkGuestOrdersToUser(String userId, String phoneNumber) {
        LOG.debug("Request to link guest orders for user {} with phone {}", userId, phoneNumber);

        if (phoneNumber == null || phoneNumber.isEmpty()) {
            LOG.info("Phone number is empty, skipping order linking");
            return 0;
        }

        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            LOG.warn("User {} not found, cannot link orders", userId);
            return 0;
        }

        User user = userOpt.orElseThrow();

        try {
            String normalizedPhone = normalizePhoneNumber(phoneNumber);
            LOG.debug("Searching for guest orders with normalized phone: {}", normalizedPhone);

            // Find all guest orders with matching phone
            java.util.List<Order> guestOrders = orderRepository.findByUserIsNullAndPhone(normalizedPhone);

            if (guestOrders.isEmpty()) {
                LOG.info("No guest orders found for phone: {}", normalizedPhone);
                return 0;
            }

            ZonedDateTime now = ZonedDateTime.now();
            int linkedCount = 0;

            for (Order order : guestOrders) {
                // Defensive check: skip if already linked
                if (order.getUser() != null) {
                    LOG.warn("Order {} already linked to user {}, skipping", order.getId(), order.getUser().getId());
                    continue;
                }

                order.setUser(user);
                order.setLinkedAt(now);
                orderRepository.save(order);
                linkedCount++;
            }

            LOG.info("Linked {} guest orders to user {}", linkedCount, userId);
            return linkedCount;
        } catch (Exception e) {
            LOG.error("Error linking orders for user {}", userId, e);
            return 0;
        }
    }

    /**
     * Update phone number for all active orders belonging to a user.
     * Active orders are: PENDING, CONFIRMED, SHIPPED.
     * Only updates the phone number field.
     *
     * @param user the user whose orders should be updated
     * @return the number of orders that were updated
     */
    @Transactional
    @BatchSize(size = 100)
    public int updateUserActiveOrdersPhone(User user) {
        LOG.debug("Request to update active orders phone for user {}", user.getId());

        if (user.getPhone() == null || user.getPhone().isEmpty()) {
            LOG.info("User {} has no phone number, skipping order update", user.getId());
            return 0;
        }

        try {
            // Find all active orders for this user
            List<Order> activeOrders = orderRepository.findAll().stream()
                .filter(order -> order.getUser() != null && order.getUser().getId().equals(user.getId()))
                .filter(order -> order.getStatus() == OrderStatus.PENDING ||
                                order.getStatus() == OrderStatus.CALLBACK ||
                                order.getStatus() == OrderStatus.CONFIRMED ||
                                order.getStatus() == OrderStatus.SHIPPED)
                .toList();

            if (activeOrders.isEmpty()) {
                LOG.info("No active orders found for user {}", user.getId());
                return 0;
            }

            // Update phone number for all orders
            for (Order order : activeOrders) {
                order.setPhone(user.getPhone());
            }

            // Batch save all orders at once
            orderRepository.saveAll(activeOrders);

            int updatedCount = activeOrders.size();
            LOG.info("Updated phone number for {} active orders for user {}", updatedCount, user.getId());
            return updatedCount;
        } catch (Exception e) {
            LOG.error("Error updating orders phone for user {}", user.getId(), e);
            return 0;
        }
    }

    /**
     * Export all orders to Excel format.
     *
     * @return byte array containing the Excel file
     * @throws IOException if there's an error creating the Excel file
     */
    @Transactional(readOnly = true)
    public byte[] exportOrdersToExcel() throws IOException {
        LOG.debug("Request to export all orders to Excel");

        // Fetch all active orders, sorted by creation date descending
        Specification<Order> spec = Specification.where(OrderSpecifications.activeOnly());
        Pageable pageable = PageRequest.of(0, Integer.MAX_VALUE, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<Order> orders = orderRepository.findAll(spec, pageable).getContent();

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Orders");

            // Create header row with styling
            Row headerRow = sheet.createRow(0);
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setFontHeightInPoints((short) 12);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setBorderBottom(BorderStyle.THIN);
            headerStyle.setBorderTop(BorderStyle.THIN);
            headerStyle.setBorderLeft(BorderStyle.THIN);
            headerStyle.setBorderRight(BorderStyle.THIN);

            String[] headers = {
                "Order ID", "Unique ID", "Status", "Customer Name", "Phone", "Email",
                "Wilaya", "City", "Street Address", "Postal Code",
                "Items", "Total Amount", "Shipping Cost", "Shipping Provider", "Shipping Method",
                "User ID", "User Login", "Created By", "Created At", "Updated At"
            };

            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            // Create date formatter
            DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

            // Create cell style for data
            CellStyle dataStyle = workbook.createCellStyle();
            dataStyle.setBorderBottom(BorderStyle.THIN);
            dataStyle.setBorderTop(BorderStyle.THIN);
            dataStyle.setBorderLeft(BorderStyle.THIN);
            dataStyle.setBorderRight(BorderStyle.THIN);

            // Populate data rows
            int rowNum = 1;
            for (Order order : orders) {
                Row row = sheet.createRow(rowNum++);

                // Build items summary
                StringBuilder itemsSummary = new StringBuilder();
                if (order.getOrderItems() != null && !order.getOrderItems().isEmpty()) {
                    for (OrderItem item : order.getOrderItems()) {
                        if (itemsSummary.length() > 0) {
                            itemsSummary.append("; ");
                        }
                        if (item.getItemType() == OrderItemType.BOOK && item.getBook() != null) {
                            itemsSummary.append(item.getBook().getTitle())
                                .append(" x").append(item.getQuantity());
                        } else if (item.getItemType() == OrderItemType.PACK && item.getBookPack() != null) {
                            itemsSummary.append(item.getBookPack().getTitle())
                                .append(" (Pack) x").append(item.getQuantity());
                        }
                    }
                }

                createCell(row, 0, order.getId() != null ? order.getId().toString() : "", dataStyle);
                createCell(row, 1, order.getUniqueId(), dataStyle);
                createCell(row, 2, order.getStatus() != null ? order.getStatus().toString() : "", dataStyle);
                createCell(row, 3, order.getFullName(), dataStyle);
                createCell(row, 4, order.getPhone(), dataStyle);
                createCell(row, 5, order.getEmail(), dataStyle);
                createCell(row, 6, order.getWilaya(), dataStyle);
                createCell(row, 7, order.getCity(), dataStyle);
                createCell(row, 8, order.getStreetAddress(), dataStyle);
                createCell(row, 9, order.getPostalCode(), dataStyle);
                createCell(row, 10, itemsSummary.toString(), dataStyle);
                createCell(row, 11, order.getTotalAmount() != null ? order.getTotalAmount().toString() : "", dataStyle);
                createCell(row, 12, order.getShippingCost() != null ? order.getShippingCost().toString() : "", dataStyle);
                createCell(row, 13, order.getShippingProvider() != null ? order.getShippingProvider().toString() : "", dataStyle);
                createCell(row, 14, order.getShippingMethod() != null ? order.getShippingMethod().toString() : "", dataStyle);
                createCell(row, 15, order.getUser() != null ? order.getUser().getId() : "", dataStyle);
                createCell(row, 16, order.getUser() != null ? order.getUser().getLogin() : "", dataStyle);
                createCell(row, 17, order.getCreatedBy(), dataStyle);
                createCell(row, 18, order.getCreatedAt() != null ? dateFormatter.format(order.getCreatedAt()) : "", dataStyle);
                createCell(row, 19, order.getUpdatedAt() != null ? dateFormatter.format(order.getUpdatedAt()) : "", dataStyle);
            }

            // Auto-size columns
            for (int i = 0; i < headers.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            LOG.info("Successfully exported {} orders to Excel", orders.size());
            return out.toByteArray();
        }
    }

    /**
     * Helper method to create a cell with value and style.
     */
    private void createCell(Row row, int column, String value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value != null ? value : "");
        cell.setCellStyle(style);
    }
}
