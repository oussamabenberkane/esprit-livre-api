package com.oussamabenberkane.espritlivre.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.oussamabenberkane.espritlivre.domain.enumeration.DeliveryFeeMethod;
import com.oussamabenberkane.espritlivre.domain.enumeration.OrderOrigin;
import com.oussamabenberkane.espritlivre.domain.enumeration.OrderStatus;
import com.oussamabenberkane.espritlivre.domain.enumeration.ShippingMethod;
import com.oussamabenberkane.espritlivre.domain.enumeration.ShippingProvider;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.Set;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

/**
 * A Order.
 */
@Entity
@Table(name = "jhi_order")
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
@SuppressWarnings("common-java:DuplicatedBlocks")
public class Order implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "orderSequenceGenerator")
    @SequenceGenerator(name = "orderSequenceGenerator", sequenceName = "order_seq", allocationSize = 1)
    @Column(name = "id")
    private Long id;

    @Column(name = "unique_id")
    private String uniqueId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private OrderStatus status;

    @Column(name = "total_amount", precision = 21, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "shipping_cost", precision = 21, scale = 2)
    private BigDecimal shippingCost;

    @Enumerated(EnumType.STRING)
    @Column(name = "shipping_provider")
    private ShippingProvider shippingProvider;

    @Enumerated(EnumType.STRING)
    @Column(name = "shipping_method")
    private ShippingMethod shippingMethod;

    @Column(name = "full_name")
    private String fullName;

    @NotNull
    @Column(name = "phone", nullable = false)
    private String phone;

    @Column(name = "email")
    private String email;

    @Column(name = "street_address")
    private String streetAddress;

    @Column(name = "wilaya")
    private String wilaya;

    @Column(name = "city")
    private String city;

    @Column(name = "postal_code")
    private String postalCode;

    @Column(name = "created_at")
    private ZonedDateTime createdAt;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_at")
    private ZonedDateTime updatedAt;

    @Column(name = "linked_at")
    private ZonedDateTime linkedAt;

    @Column(name = "active", columnDefinition = "boolean default true")
    private Boolean active;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "deleted_by", length = 50)
    private String deletedBy;

    @Column(name = "provider_order_id")
    private String providerOrderId;

    @Column(name = "tracking_number")
    private String trackingNumber;

    @Column(name = "shipping_label_url", length = 500)
    private String shippingLabelUrl;

    @Column(name = "is_stopdesk")
    private Boolean isStopDesk;

    @Column(name = "stopdesk_id", length = 100)
    private String stopDeskId;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_fee_method", length = 20)
    private DeliveryFeeMethod deliveryFeeMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_fee_provider", length = 20)
    private ShippingProvider deliveryFeeProvider;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_origin", length = 20)
    private OrderOrigin orderOrigin;

    @Column(name = "visitor_id", length = 64)
    private String visitorId;

    @ManyToOne(fetch = FetchType.LAZY)
    private User user;

    @OneToMany(fetch = FetchType.LAZY, mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @JsonIgnoreProperties(value = { "order", "book" }, allowSetters = true)
    private Set<OrderItem> orderItems = new HashSet<>();

    // jhipster-needle-entity-add-field - JHipster will add fields here

    public Long getId() {
        return this.id;
    }

    public Order id(Long id) {
        this.setId(id);
        return this;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUniqueId() {
        return this.uniqueId;
    }

    public Order uniqueId(String uniqueId) {
        this.setUniqueId(uniqueId);
        return this;
    }

    public void setUniqueId(String uniqueId) {
        this.uniqueId = uniqueId;
    }

    public OrderStatus getStatus() {
        return this.status;
    }

    public Order status(OrderStatus status) {
        this.setStatus(status);
        return this;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public BigDecimal getTotalAmount() {
        return this.totalAmount;
    }

    public Order totalAmount(BigDecimal totalAmount) {
        this.setTotalAmount(totalAmount);
        return this;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public BigDecimal getShippingCost() {
        return this.shippingCost;
    }

    public Order shippingCost(BigDecimal shippingCost) {
        this.setShippingCost(shippingCost);
        return this;
    }

    public void setShippingCost(BigDecimal shippingCost) {
        this.shippingCost = shippingCost;
    }

    public ShippingProvider getShippingProvider() {
        return this.shippingProvider;
    }

    public Order shippingProvider(ShippingProvider shippingProvider) {
        this.setShippingProvider(shippingProvider);
        return this;
    }

    public void setShippingProvider(ShippingProvider shippingProvider) {
        this.shippingProvider = shippingProvider;
    }

    public ShippingMethod getShippingMethod() {
        return this.shippingMethod;
    }

    public Order shippingMethod(ShippingMethod shippingMethod) {
        this.setShippingMethod(shippingMethod);
        return this;
    }

    public void setShippingMethod(ShippingMethod shippingMethod) {
        this.shippingMethod = shippingMethod;
    }

    public String getFullName() {
        return this.fullName;
    }

    public Order fullName(String fullName) {
        this.setFullName(fullName);
        return this;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getPhone() {
        return this.phone;
    }

    public Order phone(String phone) {
        this.setPhone(phone);
        return this;
    }

    public void setPhone(String phone) {
        this.phone = normalizePhoneNumber(phone);
    }

    private static String normalizePhoneNumber(String phone) {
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

    public String getEmail() {
        return this.email;
    }

    public Order email(String email) {
        this.setEmail(email);
        return this;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getStreetAddress() {
        return this.streetAddress;
    }

    public Order streetAddress(String streetAddress) {
        this.setStreetAddress(streetAddress);
        return this;
    }

    public void setStreetAddress(String streetAddress) {
        this.streetAddress = streetAddress;
    }

    public String getWilaya() {
        return this.wilaya;
    }

    public Order wilaya(String wilaya) {
        this.setWilaya(wilaya);
        return this;
    }

    public void setWilaya(String wilaya) {
        this.wilaya = wilaya;
    }

    public String getCity() {
        return this.city;
    }

    public Order city(String city) {
        this.setCity(city);
        return this;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getPostalCode() {
        return this.postalCode;
    }

    public Order postalCode(String postalCode) {
        this.setPostalCode(postalCode);
        return this;
    }

    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    public ZonedDateTime getCreatedAt() {
        return this.createdAt;
    }

    public Order createdAt(ZonedDateTime createdAt) {
        this.setCreatedAt(createdAt);
        return this;
    }

    public void setCreatedAt(ZonedDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public String getCreatedBy() {
        return this.createdBy;
    }

    public Order createdBy(String createdBy) {
        this.setCreatedBy(createdBy);
        return this;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public ZonedDateTime getUpdatedAt() {
        return this.updatedAt;
    }

    public Order updatedAt(ZonedDateTime updatedAt) {
        this.setUpdatedAt(updatedAt);
        return this;
    }

    public void setUpdatedAt(ZonedDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public ZonedDateTime getLinkedAt() {
        return this.linkedAt;
    }

    public Order linkedAt(ZonedDateTime linkedAt) {
        this.setLinkedAt(linkedAt);
        return this;
    }

    public void setLinkedAt(ZonedDateTime linkedAt) {
        this.linkedAt = linkedAt;
    }

    public Boolean getActive() {
        return this.active;
    }

    public Order active(Boolean active) {
        this.setActive(active);
        return this;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public Instant getDeletedAt() {
        return this.deletedAt;
    }

    public Order deletedAt(Instant deletedAt) {
        this.setDeletedAt(deletedAt);
        return this;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public String getDeletedBy() {
        return this.deletedBy;
    }

    public Order deletedBy(String deletedBy) {
        this.setDeletedBy(deletedBy);
        return this;
    }

    public void setDeletedBy(String deletedBy) {
        this.deletedBy = deletedBy;
    }

    public User getUser() {
        return this.user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Order user(User user) {
        this.setUser(user);
        return this;
    }

    public Set<OrderItem> getOrderItems() {
        return this.orderItems;
    }

    public void setOrderItems(Set<OrderItem> orderItems) {
        if (this.orderItems != null) {
            this.orderItems.forEach(i -> i.setOrder(null));
        }
        if (orderItems != null) {
            orderItems.forEach(i -> i.setOrder(this));
        }
        this.orderItems = orderItems;
    }

    public Order orderItems(Set<OrderItem> orderItems) {
        this.setOrderItems(orderItems);
        return this;
    }

    public Order addOrderItem(OrderItem orderItem) {
        this.orderItems.add(orderItem);
        orderItem.setOrder(this);
        return this;
    }

    public Order removeOrderItem(OrderItem orderItem) {
        this.orderItems.remove(orderItem);
        orderItem.setOrder(null);
        return this;
    }

    public String getProviderOrderId() {
        return this.providerOrderId;
    }

    public Order providerOrderId(String providerOrderId) {
        this.setProviderOrderId(providerOrderId);
        return this;
    }

    public void setProviderOrderId(String providerOrderId) {
        this.providerOrderId = providerOrderId;
    }

    public String getTrackingNumber() {
        return this.trackingNumber;
    }

    public Order trackingNumber(String trackingNumber) {
        this.setTrackingNumber(trackingNumber);
        return this;
    }

    public void setTrackingNumber(String trackingNumber) {
        this.trackingNumber = trackingNumber;
    }

    public String getShippingLabelUrl() {
        return this.shippingLabelUrl;
    }

    public Order shippingLabelUrl(String shippingLabelUrl) {
        this.setShippingLabelUrl(shippingLabelUrl);
        return this;
    }

    public void setShippingLabelUrl(String shippingLabelUrl) {
        this.shippingLabelUrl = shippingLabelUrl;
    }

    public Boolean getIsStopDesk() {
        return this.isStopDesk;
    }

    public Order isStopDesk(Boolean isStopDesk) {
        this.setIsStopDesk(isStopDesk);
        return this;
    }

    public void setIsStopDesk(Boolean isStopDesk) {
        this.isStopDesk = isStopDesk;
    }

    public String getStopDeskId() {
        return this.stopDeskId;
    }

    public Order stopDeskId(String stopDeskId) {
        this.setStopDeskId(stopDeskId);
        return this;
    }

    public void setStopDeskId(String stopDeskId) {
        this.stopDeskId = stopDeskId;
    }

    public DeliveryFeeMethod getDeliveryFeeMethod() {
        return this.deliveryFeeMethod;
    }

    public Order deliveryFeeMethod(DeliveryFeeMethod deliveryFeeMethod) {
        this.setDeliveryFeeMethod(deliveryFeeMethod);
        return this;
    }

    public void setDeliveryFeeMethod(DeliveryFeeMethod deliveryFeeMethod) {
        this.deliveryFeeMethod = deliveryFeeMethod;
    }

    public ShippingProvider getDeliveryFeeProvider() {
        return this.deliveryFeeProvider;
    }

    public Order deliveryFeeProvider(ShippingProvider deliveryFeeProvider) {
        this.setDeliveryFeeProvider(deliveryFeeProvider);
        return this;
    }

    public void setDeliveryFeeProvider(ShippingProvider deliveryFeeProvider) {
        this.deliveryFeeProvider = deliveryFeeProvider;
    }

    public OrderOrigin getOrderOrigin() {
        return this.orderOrigin;
    }

    public Order orderOrigin(OrderOrigin orderOrigin) {
        this.setOrderOrigin(orderOrigin);
        return this;
    }

    public void setOrderOrigin(OrderOrigin orderOrigin) {
        this.orderOrigin = orderOrigin;
    }

    public String getVisitorId() {
        return this.visitorId;
    }

    public void setVisitorId(String visitorId) {
        this.visitorId = visitorId;
    }

    // jhipster-needle-entity-add-getters-setters - JHipster will add getters and setters here

    @PrePersist
    public void prePersist() {
        if (this.active == null) {
            this.active = true;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Order)) {
            return false;
        }
        return getId() != null && getId().equals(((Order) o).getId());
    }

    @Override
    public int hashCode() {
        // see https://vladmihalcea.com/how-to-implement-equals-and-hashcode-using-the-jpa-entity-identifier/
        return getClass().hashCode();
    }

    // prettier-ignore
    @Override
    public String toString() {
        return "Order{" +
            "id=" + getId() +
            ", uniqueId='" + getUniqueId() + "'" +
            ", status='" + getStatus() + "'" +
            ", totalAmount=" + getTotalAmount() +
            ", shippingCost=" + getShippingCost() +
            ", shippingProvider='" + getShippingProvider() + "'" +
            ", shippingMethod='" + getShippingMethod() + "'" +
            ", deliveryFeeMethod='" + getDeliveryFeeMethod() + "'" +
            ", deliveryFeeProvider='" + getDeliveryFeeProvider() + "'" +
            ", fullName='" + getFullName() + "'" +
            ", phone='" + getPhone() + "'" +
            ", email='" + getEmail() + "'" +
            ", streetAddress='" + getStreetAddress() + "'" +
            ", wilaya='" + getWilaya() + "'" +
            ", city='" + getCity() + "'" +
            ", postalCode='" + getPostalCode() + "'" +
            ", providerOrderId='" + getProviderOrderId() + "'" +
            ", trackingNumber='" + getTrackingNumber() + "'" +
            ", isStopDesk=" + getIsStopDesk() +
            ", createdAt='" + getCreatedAt() + "'" +
            ", createdBy='" + getCreatedBy() + "'" +
            ", updatedAt='" + getUpdatedAt() + "'" +
            "}";
    }
}
