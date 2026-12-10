package com.oussamabenberkane.espritlivre.domain.enumeration;

/**
 * The OrderStatus enumeration.
 */
public enum OrderStatus {
    PENDING,
    /** No answer to a confirmation call yet: to be called again. */
    CALLBACK,
    /** Never answered after several calls: likely a fake order. */
    NO_ANSWER,
    CONFIRMED,
    SHIPPED,
    DELIVERED,
    CANCELLED,
}
