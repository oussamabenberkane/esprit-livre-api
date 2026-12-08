package com.oussamabenberkane.espritlivre.domain.enumeration;

/**
 * PENDING: e-mail not confirmed yet, or a WhatsApp number the customer typed instead of the order's
 * (confirmed by the team during the order confirmation call). Only SUBSCRIBED contacts are exported.
 */
public enum MarketingContactStatus {
    PENDING,
    SUBSCRIBED,
    UNSUBSCRIBED,
}
