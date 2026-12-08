package com.oussamabenberkane.espritlivre.service.dto.newsletter;

import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingChannel;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingConsentEventType;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingConsentSource;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingContactStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Requests and answers of the newsletter consent API (storefront and admin). */
public final class Newsletter {

    private Newsletter() {}

    /** Where a request came from, stored with each consent as proof. */
    public record RequestMeta(String ip, String userAgent) {}

    /** Identifies the order a thank-you page belongs to: its number and the phone typed at checkout. */
    public record OrderProof(String orderUniqueId, String phone) {}

    /**
     * @param whatsapp true when the customer clicked the WhatsApp button
     * @param whatsappPhone another number than the order's, when the customer changed it; else null
     * @param email address to confirm, when the customer asked for e-mails; else null
     */
    public record SubscribeRequest(
        String orderUniqueId,
        String phone,
        boolean whatsapp,
        String whatsappPhone,
        String email,
        String version,
        String lang
    ) {}

    /** Status of the order's contacts, null when the customer never subscribed on that channel. */
    public record ContactsState(MarketingContactStatus whatsapp, MarketingContactStatus email, boolean whatsappPhoneEdited) {}

    public record TokenRequest(String token, String version) {}

    public enum LinkOutcome {
        DONE,
        ALREADY_DONE,
        EXPIRED,
        REFUSED,
        INVALID,
    }

    public record LinkResult(LinkOutcome outcome, MarketingChannel channel) {}

    // ---------- admin ----------

    public record ChannelCounts(long subscribed, long pending, long unsubscribed) {}

    public record WeekPoint(LocalDate weekStart, long email, long whatsapp) {}

    public record Overview(ChannelCounts email, ChannelCounts whatsapp, long pastCustomersToAsk, List<WeekPoint> weeks) {}

    public record ContactRow(
        Long id,
        MarketingChannel channel,
        String address,
        MarketingContactStatus status,
        String firstName,
        String lastName,
        MarketingConsentSource source,
        String consentTextVersion,
        String orderUniqueId,
        boolean phoneEdited,
        Instant consentedAt,
        Instant confirmedAt,
        Instant unsubscribedAt
    ) {}

    public record EventRow(
        MarketingConsentEventType event,
        MarketingConsentSource source,
        String consentTextVersion,
        String detail,
        String ip,
        String userAgent,
        Instant createdAt,
        String createdBy
    ) {}

    public enum AdminAction {
        /** Stop sending anything to this contact. */
        UNSUBSCRIBE,
        /** A WhatsApp number the customer typed, confirmed by phone during the order call. */
        CONFIRM_WHATSAPP,
    }

    public record AdminStatusRequest(AdminAction action) {}

    public record ImportResult(int read, int unsubscribed, int alreadyUnsubscribed, int unknown) {}
}
