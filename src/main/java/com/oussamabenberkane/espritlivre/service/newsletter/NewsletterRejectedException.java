package com.oussamabenberkane.espritlivre.service.newsletter;

/**
 * A public newsletter request that cannot be honoured (unknown or old order, phone mismatch,
 * invalid address, stale consent text). The API answers 400 without saying which, so it never
 * reveals whether an order, a number or an address exists.
 */
public class NewsletterRejectedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public NewsletterRejectedException(String reason) {
        super(reason);
    }
}
