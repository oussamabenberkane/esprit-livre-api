package com.oussamabenberkane.espritlivre.web.rest;

import com.oussamabenberkane.espritlivre.domain.enumeration.OrderStatus;
import com.oussamabenberkane.espritlivre.repository.OrderRepository;
import com.oussamabenberkane.espritlivre.security.AuthoritiesConstants;
import com.oussamabenberkane.espritlivre.security.SecurityUtils;
import com.oussamabenberkane.espritlivre.service.OrderService;
import com.oussamabenberkane.espritlivre.service.ValidationService;
import com.oussamabenberkane.espritlivre.service.dto.OrderDTO;
import com.oussamabenberkane.espritlivre.service.dto.OrderItemDTO;
import com.oussamabenberkane.espritlivre.service.dto.OrderPageResponse;
import com.oussamabenberkane.espritlivre.web.rest.errors.BadRequestAlertException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import tech.jhipster.web.util.HeaderUtil;
import tech.jhipster.web.util.PaginationUtil;
import tech.jhipster.web.util.ResponseUtil;

/**
 * REST controller for managing {@link com.oussamabenberkane.espritlivre.domain.Order}.
 */
@RestController
@RequestMapping("/api/orders")
public class OrderResource {

    private static final Logger LOG = LoggerFactory.getLogger(OrderResource.class);

    private static final String ENTITY_NAME = "order";

    @Value("${jhipster.clientApp.name}")
    private String applicationName;

    private final OrderService orderService;

    private final OrderRepository orderRepository;

    private final ValidationService validationService;

    public OrderResource(OrderService orderService, OrderRepository orderRepository, ValidationService validationService) {
        this.orderService = orderService;
        this.orderRepository = orderRepository;
        this.validationService = validationService;
    }

    /**
     * {@code GET  /orders/export} : Export all orders to Excel (admin only).
     *
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the Excel file as a byte array.
     */
    @GetMapping("/export")
    @PreAuthorize("hasAuthority(\"" + AuthoritiesConstants.ADMIN + "\")")
    public ResponseEntity<Resource> exportOrders() {
        LOG.debug("REST request to export all orders to Excel");

        try {
            byte[] excelData = orderService.exportOrdersToExcel();

            // Generate filename with current timestamp
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String filename = "orders_export_" + timestamp + ".xlsx";

            ByteArrayResource resource = new ByteArrayResource(excelData);

            return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(excelData.length)
                .body(resource);
        } catch (IOException e) {
            LOG.error("Failed to export orders to Excel", e);
            throw new BadRequestAlertException("Failed to export orders", ENTITY_NAME, "exportfailed");
        }
    }

    /**
     * {@code POST  /orders} : Create a new order.
     * Public endpoint - allows guest checkout (no authentication required).
     * Admin-specific: Admins can specify a user.id in the orderDTO to create orders for specific users.
     * Regular users/guests: The user field in orderDTO is ignored, order is created for the authenticated user or as guest.
     *
     * @param orderDTO the orderDTO to create.
     * @return the {@link ResponseEntity} with status {@code 201 (Created)} and with body the new orderDTO, or with status {@code 400 (Bad Request)} if the order has already an ID.
     * @throws URISyntaxException if the Location URI syntax is incorrect.
     */
    @PostMapping("")
    public ResponseEntity<OrderDTO> createOrder(
        @Valid @RequestBody OrderDTO orderDTO,
        @RequestHeader(value = "X-Visitor-Id", required = false) String visitorId
    ) throws URISyntaxException {
        LOG.debug("REST request to create Order : {}", orderDTO);
        if (orderDTO.getId() != null) {
            throw new BadRequestAlertException("A new order cannot already have an ID", ENTITY_NAME, "idexists");
        }
        orderDTO = orderService.create(orderDTO, visitorId);
        return ResponseEntity.created(new URI("/api/orders/" + orderDTO.getId()))
            .headers(HeaderUtil.createEntityCreationAlert(applicationName, true, ENTITY_NAME, orderDTO.getId().toString()))
            .body(orderDTO);
    }

    /**
     * {@code PUT  /orders/:id} : Updates an existing order.
     * Admin-only endpoint.
     * Updates customer details (fullName, phone, email, wilaya, city, streetAddress),
     * shipping fields (shippingMethod, shippingProvider, shippingCost, stopDeskId, isStopDesk),
     * and status.
     * Stock management: When status changes to DELIVERED, stock is automatically decremented.
     * When status changes from DELIVERED to another status, stock is restored.
     * Shipping parcel is auto-created when status changes to CONFIRMED.
     *
     * @param id the id of the order to update.
     * @param orderDTO the orderDTO containing the fields to update.
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and with body the updated orderDTO,
     * or with status {@code 400 (Bad Request)} if the orderDTO is not valid,
     * or with status {@code 404 (Not Found)} if the order doesn't exist.
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority(\"" + AuthoritiesConstants.ADMIN + "\")")
    public ResponseEntity<OrderDTO> updateOrder(
        @PathVariable(value = "id", required = false) final Long id,
        @Valid @RequestBody OrderDTO orderDTO
    ) {
        LOG.debug("REST request to update Order: {}", id);
        if (orderDTO.getId() == null) {
            throw new BadRequestAlertException("Invalid id", ENTITY_NAME, "idnull");
        }
        if (!Objects.equals(id, orderDTO.getId())) {
            throw new BadRequestAlertException("Invalid ID", ENTITY_NAME, "idinvalid");
        }

        if (!orderRepository.existsById(id)) {
            throw new BadRequestAlertException("Entity not found", ENTITY_NAME, "idnotfound");
        }

        orderDTO = orderService.update(id, orderDTO);
        return ResponseEntity.ok()
            .headers(HeaderUtil.createEntityUpdateAlert(applicationName, true, ENTITY_NAME, orderDTO.getId().toString()))
            .body(orderDTO);
    }

    /**
     * {@code PUT  /orders/:id/items} : Replaces the items of an existing order.
     * Admin-only endpoint. The order total is recomputed; a parcel already created at the carrier is not changed.
     * Kept apart from {@link #updateOrder}, which receives the items as read from the order and ignores them.
     *
     * @param id the id of the order.
     * @param items every item the order must have: with an id to keep or change one, without to add one.
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and with body the updated order,
     * or with status {@code 400 (Bad Request)} if a line is not valid or the order is already delivered.
     */
    @PutMapping("/{id}/items")
    @PreAuthorize("hasAuthority(\"" + AuthoritiesConstants.ADMIN + "\")")
    public ResponseEntity<OrderDTO> updateOrderItems(@PathVariable("id") final Long id, @RequestBody List<OrderItemDTO> items) {
        LOG.debug("REST request to update the items of Order: {}", id);
        OrderDTO orderDTO = orderService.updateItems(id, items);
        return ResponseEntity.ok()
            .headers(HeaderUtil.createEntityUpdateAlert(applicationName, true, ENTITY_NAME, id.toString()))
            .body(orderDTO);
    }

    /**
     * {@code GET  /orders} : get all orders.
     * Regular users see only their own orders.
     * Admins see all orders.
     * Response includes live status updates from shipping providers and refresh counts.
     *
     * @param pageable the pagination information.
     * @param search the search term (searches in order ID, customer name, email, phone).
     * @param status the order status filter.
     * @param dateFrom the start date filter.
     * @param dateTo the end date filter.
     * @param minAmount the minimum total amount filter.
     * @param maxAmount the maximum total amount filter.
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the OrderPageResponse containing orders and refresh info.
     */
    @GetMapping("")
    @PreAuthorize("hasAuthority(\"" + AuthoritiesConstants.USER + "\")")
    public ResponseEntity<OrderPageResponse> getAllOrders(
        @org.springdoc.core.annotations.ParameterObject Pageable pageable,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) OrderStatus status,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) ZonedDateTime dateFrom,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) ZonedDateTime dateTo,
        @RequestParam(required = false) @DecimalMin("0") BigDecimal minAmount,
        @RequestParam(required = false) @DecimalMin("0") BigDecimal maxAmount
    ) {
        LOG.debug("REST request to get a page of Orders");

        validationService.validateAmountRange(minAmount, maxAmount, ENTITY_NAME);
        validationService.validateDateRange(dateFrom, dateTo, ENTITY_NAME);

        boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
        OrderPageResponse response;

        if (isAdmin) {
            // Admin sees all orders
            response = orderService.findAll(pageable, search, status, dateFrom, dateTo, minAmount, maxAmount);
        } else {
            // Regular user sees only their orders
            response = orderService.findAllForCurrentUser(pageable, search, status, dateFrom, dateTo, minAmount, maxAmount);
        }

        HttpHeaders headers = PaginationUtil.generatePaginationHttpHeaders(ServletUriComponentsBuilder.fromCurrentRequest(), response.getPage());
        return ResponseEntity.ok().headers(headers).body(response);
    }

    /**
     * {@code GET  /orders/:id} : get the "id" order.
     * Regular users can only get their own orders.
     * Admins can get any order.
     *
     * @param id the id of the orderDTO to retrieve.
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and with body the orderDTO, or with status {@code 404 (Not Found)}.
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority(\"" + AuthoritiesConstants.USER + "\")")
    public ResponseEntity<OrderDTO> getOrder(@PathVariable("id") Long id) {
        LOG.debug("REST request to get Order : {}", id);
        // findOne in service already handles user isolation
        Optional<OrderDTO> orderDTO = orderService.findOne(id);
        return ResponseUtil.wrapOrNotFound(orderDTO);
    }

    /**
     * {@code DELETE  /orders/:id} : delete the "id" order.
     *
     * @param id the id of the orderDTO to delete.
     * @return the {@link ResponseEntity} with status {@code 204 (NO_CONTENT)}.
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority(\"" + AuthoritiesConstants.ADMIN + "\")")
    public ResponseEntity<Void> deleteOrder(@PathVariable("id") Long id) {
        LOG.debug("REST request to delete Order : {}", id);
        orderService.delete(id);
        return ResponseEntity.noContent()
            .headers(HeaderUtil.createEntityDeletionAlert(applicationName, true, ENTITY_NAME, id.toString()))
            .build();
    }
}
