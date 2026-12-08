package com.oussamabenberkane.espritlivre.domain.enumeration;

/** Screen or process that produced a consent change. */
public enum MarketingConsentSource {
    /** The thank-you page after an order. */
    THANK_YOU,
    /** The personal link in the one-off e-mail to past customers. */
    REPERMISSION,
    /** Unsubscribed list imported from the e-mail tool (Brevo, Klaviyo…). */
    TOOL_IMPORT,
    /** A link in an e-mail we sent (confirmation, unsubscribe). */
    EMAIL_LINK,
    /** A change made by an admin. */
    ADMIN,
}
