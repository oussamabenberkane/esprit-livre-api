package com.oussamabenberkane.espritlivre.domain;

import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingConsentEventType;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingConsentSource;
import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;

/** Immutable journal line: one change of a {@link MarketingContact}, with where it came from. */
@Entity
@Table(name = "marketing_consent_event")
public class MarketingConsentEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "marketingConsentEventSequenceGenerator")
    @SequenceGenerator(name = "marketingConsentEventSequenceGenerator", sequenceName = "marketing_consent_event_seq", allocationSize = 1)
    @Column(name = "id")
    private Long id;

    @Column(name = "contact_id", nullable = false)
    private Long contactId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event", nullable = false, length = 20)
    private MarketingConsentEventType event;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", length = 20)
    private MarketingConsentSource source;

    @Column(name = "consent_text_version", length = 40)
    private String consentTextVersion;

    @Column(name = "detail", length = 255)
    private String detail;

    @Column(name = "ip", length = 64)
    private String ip;

    @Column(name = "user_agent", length = 400)
    private String userAgent;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    public MarketingConsentEvent() {}

    public MarketingConsentEvent(
        Long contactId,
        MarketingConsentEventType event,
        MarketingConsentSource source,
        String consentTextVersion,
        String detail,
        String ip,
        String userAgent,
        Instant createdAt,
        String createdBy
    ) {
        this.contactId = contactId;
        this.event = event;
        this.source = source;
        this.consentTextVersion = consentTextVersion;
        this.detail = detail;
        this.ip = ip;
        this.userAgent = userAgent;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    public Long getId() {
        return id;
    }

    public Long getContactId() {
        return contactId;
    }

    public MarketingConsentEventType getEvent() {
        return event;
    }

    public MarketingConsentSource getSource() {
        return source;
    }

    public String getConsentTextVersion() {
        return consentTextVersion;
    }

    public String getDetail() {
        return detail;
    }

    public String getIp() {
        return ip;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }
}
