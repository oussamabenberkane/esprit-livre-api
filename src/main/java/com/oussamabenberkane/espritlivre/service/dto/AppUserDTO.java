package com.oussamabenberkane.espritlivre.service.dto;

import com.oussamabenberkane.espritlivre.service.dto.customer.CustomerOrderStats;
import com.oussamabenberkane.espritlivre.domain.enumeration.ShippingMethod;
import com.oussamabenberkane.espritlivre.domain.enumeration.ShippingProvider;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * DTO for App User registration and profile management.
 */
public class AppUserDTO {

    private String id;

    private Instant createdDate;

    @Size(max = 50)
    private String login;

    @Size(max = 50)
    private String firstName;

    @NotNull
    @Size(max = 50)
    private String lastName;

    @Email
    @Size(min = 5, max = 254)
    private String email;

    @Size(min = 2, max = 10)
    private String langKey;

    @Size(max = 256)
    private String imageUrl;

    @NotNull
    @Size(max = 20)
    private String phone;

    @Size(max = 100)
    private String wilaya;

    @Size(max = 100)
    private String city;

    @Size(max = 500)
    private String streetAddress;

    @Size(max = 10)
    private String postalCode;

    private ShippingMethod defaultShippingMethod;

    private ShippingProvider defaultShippingProvider;

    private boolean activated = false;

    // Aggregated order statistics (populated for admin user listings only), over every order
    // attributed to the account by account link, phone or e-mail.
    // totalOrders counts non-cancelled orders; totalSpent is the gross total of delivered orders.
    private long totalOrders = 0;

    private BigDecimal totalSpent = BigDecimal.ZERO;

    private long deliveredOrders = 0;

    private long inProgressOrders = 0;

    private long cancelledOrders = 0;

    private BigDecimal inProgressAmount = BigDecimal.ZERO;

    private Instant firstOrderAt;

    private Instant lastOrderAt;

    // Getters and Setters
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getLangKey() {
        return langKey;
    }

    public void setLangKey(String langKey) {
        this.langKey = langKey;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getWilaya() {
        return wilaya;
    }

    public void setWilaya(String wilaya) {
        this.wilaya = wilaya;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getStreetAddress() {
        return streetAddress;
    }

    public void setStreetAddress(String streetAddress) {
        this.streetAddress = streetAddress;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    public ShippingMethod getDefaultShippingMethod() {
        return defaultShippingMethod;
    }

    public void setDefaultShippingMethod(ShippingMethod defaultShippingMethod) {
        this.defaultShippingMethod = defaultShippingMethod;
    }

    public ShippingProvider getDefaultShippingProvider() {
        return defaultShippingProvider;
    }

    public void setDefaultShippingProvider(ShippingProvider defaultShippingProvider) {
        this.defaultShippingProvider = defaultShippingProvider;
    }

    public Instant getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Instant createdDate) {
        this.createdDate = createdDate;
    }

    public boolean isActivated() {
        return activated;
    }

    public void setActivated(boolean activated) {
        this.activated = activated;
    }

    public long getTotalOrders() {
        return totalOrders;
    }

    public void setTotalOrders(long totalOrders) {
        this.totalOrders = totalOrders;
    }

    public BigDecimal getTotalSpent() {
        return totalSpent;
    }

    public void setTotalSpent(BigDecimal totalSpent) {
        this.totalSpent = totalSpent;
    }

    public long getDeliveredOrders() {
        return deliveredOrders;
    }

    public long getInProgressOrders() {
        return inProgressOrders;
    }

    public long getCancelledOrders() {
        return cancelledOrders;
    }

    public BigDecimal getInProgressAmount() {
        return inProgressAmount;
    }

    public Instant getFirstOrderAt() {
        return firstOrderAt;
    }

    public Instant getLastOrderAt() {
        return lastOrderAt;
    }

    public void applyOrderStats(CustomerOrderStats stats) {
        this.totalOrders = stats.orderCount();
        this.totalSpent = stats.totalSpent();
        this.deliveredOrders = stats.deliveredCount();
        this.inProgressOrders = stats.inProgressCount();
        this.cancelledOrders = stats.cancelledCount();
        this.inProgressAmount = stats.inProgressAmount();
        this.firstOrderAt = stats.firstOrderAt();
        this.lastOrderAt = stats.lastOrderAt();
    }

    @Override
    public String toString() {
        return "AppUserDTO{" +
            "id='" + id + '\'' +
            ", login='" + login + '\'' +
            ", firstName='" + firstName + '\'' +
            ", lastName='" + lastName + '\'' +
            ", email='" + email + '\'' +
            ", phone='" + phone + '\'' +
            ", wilaya='" + wilaya + '\'' +
            ", city='" + city + '\'' +
            '}';
    }
}
