package com.oussamabenberkane.espritlivre.service.newsletter;

import com.oussamabenberkane.espritlivre.config.ApplicationProperties;
import com.oussamabenberkane.espritlivre.domain.MarketingConsentEvent;
import com.oussamabenberkane.espritlivre.domain.MarketingContact;
import com.oussamabenberkane.espritlivre.domain.Order;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingChannel;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingConsentEventType;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingConsentSource;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingContactStatus;
import com.oussamabenberkane.espritlivre.domain.enumeration.OrderStatus;
import com.oussamabenberkane.espritlivre.repository.MarketingConsentEventRepository;
import com.oussamabenberkane.espritlivre.repository.MarketingContactRepository;
import com.oussamabenberkane.espritlivre.repository.OrderRepository;
import com.oussamabenberkane.espritlivre.service.MailService;
import com.oussamabenberkane.espritlivre.service.OrderService;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.ContactsState;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.LinkOutcome;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.LinkResult;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.OrderProof;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.RequestMeta;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.SubscribeRequest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Collects and keeps the proof of customers' agreement to receive new releases and offers.
 * Consent is only ever an action of the customer: a click on the thank-you page, a click on the
 * confirmation link, or a click on the personal link of the past-customers e-mail.
 */
@Service
@Transactional
public class NewsletterService {

    /** The thank-you page may subscribe only for a recent order: the page is shown right after checkout. */
    static final Duration ORDER_WINDOW = Duration.ofHours(24);
    static final Duration CONFIRMATION_VALIDITY = Duration.ofDays(7);
    /** A pending e-mail is not sent a new confirmation more often than this. */
    static final Duration RESEND_DELAY = Duration.ofMinutes(10);
    static final long REJOIN_VALIDITY_DAYS = 60;

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]{2,}$");
    /** Algerian mobile numbers: 05, 06 or 07 followed by 8 digits. */
    private static final Pattern ALGERIAN_MOBILE = Pattern.compile("^\\+213[567]\\d{8}$");

    private final MarketingContactRepository contactRepository;
    private final MarketingConsentEventRepository eventRepository;
    private final OrderRepository orderRepository;
    private final MailService mailService;
    private final RejoinTokenCodec rejoinTokens;
    private final ApplicationProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Autowired // two constructors (the other takes a Clock, for tests): tell Spring which one to use
    public NewsletterService(
        MarketingContactRepository contactRepository,
        MarketingConsentEventRepository eventRepository,
        OrderRepository orderRepository,
        MailService mailService,
        RejoinTokenCodec rejoinTokens,
        ApplicationProperties properties
    ) {
        this(contactRepository, eventRepository, orderRepository, mailService, rejoinTokens, properties, Clock.systemUTC());
    }

    NewsletterService(
        MarketingContactRepository contactRepository,
        MarketingConsentEventRepository eventRepository,
        OrderRepository orderRepository,
        MailService mailService,
        RejoinTokenCodec rejoinTokens,
        ApplicationProperties properties,
        Clock clock
    ) {
        this.contactRepository = contactRepository;
        this.eventRepository = eventRepository;
        this.orderRepository = orderRepository;
        this.mailService = mailService;
        this.rejoinTokens = rejoinTokens;
        this.properties = properties;
        this.clock = clock;
    }

    /** What the customer of this order already agreed to, so the thank-you page does not ask twice. */
    @Transactional(readOnly = true)
    public ContactsState state(OrderProof proof) {
        Order order = verifiedOrder(proof.orderUniqueId(), proof.phone());
        Optional<MarketingContact> whatsapp = contactRepository
            .findOneByChannelAndAddress(MarketingChannel.WHATSAPP, OrderService.normalizePhoneNumber(order.getPhone()))
            .or(() -> findByOrder(MarketingChannel.WHATSAPP, order.getUniqueId()));
        Optional<MarketingContact> email = Optional.ofNullable(normalizeEmail(order.getEmail()))
            .flatMap(address -> contactRepository.findOneByChannelAndAddress(MarketingChannel.EMAIL, address))
            .or(() -> findByOrder(MarketingChannel.EMAIL, order.getUniqueId()));
        return new ContactsState(
            whatsapp.map(MarketingContact::getStatus).orElse(null),
            email.map(MarketingContact::getStatus).orElse(null),
            whatsapp.map(MarketingContact::isPhoneEdited).orElse(false)
        );
    }

    private Optional<MarketingContact> findByOrder(MarketingChannel channel, String orderUniqueId) {
        return contactRepository
            .findAll((root, query, cb) -> cb.and(cb.equal(root.get("channel"), channel), cb.equal(root.get("orderUniqueId"), orderUniqueId)))
            .stream()
            .findFirst();
    }

    /** One click on the thank-you page: WhatsApp and/or e-mail for the order just placed. */
    public ContactsState subscribe(SubscribeRequest request, RequestMeta meta) {
        if (!ConsentTexts.isKnownVersion(request.version())) {
            throw new NewsletterRejectedException("unknown consent text version");
        }
        if (!request.whatsapp() && !StringUtils.hasText(request.email())) {
            throw new NewsletterRejectedException("nothing to subscribe");
        }
        Order order = verifiedOrder(request.orderUniqueId(), request.phone());
        String email = null;
        if (StringUtils.hasText(request.email())) {
            email = normalizeEmail(request.email());
            if (email == null) {
                throw new NewsletterRejectedException("invalid e-mail");
            }
        }
        String whatsappNumber = null;
        boolean phoneEdited = false;
        if (request.whatsapp()) {
            String orderPhone = OrderService.normalizePhoneNumber(order.getPhone());
            whatsappNumber = StringUtils.hasText(request.whatsappPhone()) ? OrderService.normalizePhoneNumber(request.whatsappPhone().trim()) : orderPhone;
            if (whatsappNumber == null || !ALGERIAN_MOBILE.matcher(whatsappNumber).matches()) {
                throw new NewsletterRejectedException("invalid WhatsApp number");
            }
            phoneEdited = !lastNineDigits(whatsappNumber).equals(lastNineDigits(orderPhone));
        }

        MarketingContactStatus whatsappStatus = null;
        boolean whatsappEdited = false;
        if (whatsappNumber != null) {
            MarketingContact contact = consentFromThankYou(MarketingChannel.WHATSAPP, whatsappNumber, order, request, meta, phoneEdited);
            whatsappStatus = contact.getStatus();
            whatsappEdited = contact.isPhoneEdited();
        }
        MarketingContactStatus emailStatus = null;
        if (email != null) {
            emailStatus = consentFromThankYou(MarketingChannel.EMAIL, email, order, request, meta, false).getStatus();
        }
        return new ContactsState(whatsappStatus, emailStatus, whatsappEdited);
    }

    private MarketingContact consentFromThankYou(
        MarketingChannel channel,
        String address,
        Order order,
        SubscribeRequest request,
        RequestMeta meta,
        boolean phoneEdited
    ) {
        Instant now = clock.instant();
        Optional<MarketingContact> existing = contactRepository.findOneByChannelAndAddress(channel, address);
        if (existing.isPresent() && existing.orElseThrow().getStatus() == MarketingContactStatus.SUBSCRIBED) {
            // Keep the original proof; only note that the customer said yes again.
            MarketingContact contact = existing.orElseThrow();
            journal(contact, MarketingConsentEventType.REQUESTED, MarketingConsentSource.THANK_YOU, request.version(), "already subscribed, order " + order.getUniqueId(), meta);
            return contact;
        }
        if (
            existing.isPresent() &&
            channel == MarketingChannel.EMAIL &&
            existing.orElseThrow().getStatus() == MarketingContactStatus.PENDING &&
            existing.orElseThrow().getConfirmationSentAt() != null &&
            existing.orElseThrow().getConfirmationSentAt().isAfter(now.minus(RESEND_DELAY))
        ) {
            return existing.orElseThrow(); // a confirmation just left: do not flood the inbox
        }

        MarketingContact contact = existing.orElseGet(MarketingContact::new);
        boolean created = contact.getId() == null;
        String[] names = splitName(order.getFullName());
        contact.setChannel(channel);
        contact.setAddress(address);
        contact.setFirstName(names[0]);
        contact.setLastName(names[1]);
        contact.setSource(MarketingConsentSource.THANK_YOU);
        contact.setConsentTextVersion(request.version());
        contact.setOrderUniqueId(order.getUniqueId());
        contact.setUserId(order.getUser() != null ? order.getUser().getId() : null);
        contact.setPhoneEdited(phoneEdited);
        contact.setConsentedAt(now);
        contact.setConfirmedAt(null);
        contact.setUnsubscribedAt(null);
        if (contact.getToken() == null) {
            contact.setToken(newToken());
        }
        if (created) {
            contact.setCreatedAt(now);
        }
        contact.setUpdatedAt(now);

        boolean needsCheck = channel == MarketingChannel.EMAIL || phoneEdited;
        contact.setStatus(needsCheck ? MarketingContactStatus.PENDING : MarketingContactStatus.SUBSCRIBED);
        if (channel == MarketingChannel.EMAIL) {
            contact.setConfirmationSentAt(now);
        }
        contact = contactRepository.save(contact);

        String detail = "order " + order.getUniqueId() + (phoneEdited ? ", number changed by the customer" : "");
        journal(contact, needsCheck ? MarketingConsentEventType.REQUESTED : MarketingConsentEventType.SUBSCRIBED, MarketingConsentSource.THANK_YOU, request.version(), detail, meta);

        if (channel == MarketingChannel.EMAIL) {
            mailService.sendNewsletterConfirmation(address, contact.getFirstName(), link("/newsletter/confirmer", contact.getToken()), link("/newsletter/desabonnement", contact.getToken()), request.lang());
        }
        return contact;
    }

    /** Click on the link of the confirmation e-mail. */
    public LinkResult confirm(String token, RequestMeta meta) {
        Optional<MarketingContact> found = findByToken(token);
        if (found.isEmpty() || found.orElseThrow().getChannel() != MarketingChannel.EMAIL) {
            return new LinkResult(LinkOutcome.INVALID, null);
        }
        MarketingContact contact = found.orElseThrow();
        switch (contact.getStatus()) {
            case SUBSCRIBED:
                return new LinkResult(LinkOutcome.ALREADY_DONE, contact.getChannel());
            case UNSUBSCRIBED:
                return new LinkResult(LinkOutcome.REFUSED, contact.getChannel());
            default:
                break;
        }
        Instant now = clock.instant();
        Instant sentAt = contact.getConfirmationSentAt() != null ? contact.getConfirmationSentAt() : contact.getConsentedAt();
        if (sentAt.plus(CONFIRMATION_VALIDITY).isBefore(now)) {
            return new LinkResult(LinkOutcome.EXPIRED, contact.getChannel());
        }
        contact.setStatus(MarketingContactStatus.SUBSCRIBED);
        contact.setConfirmedAt(now);
        contact.setUpdatedAt(now);
        contactRepository.save(contact);
        journal(contact, MarketingConsentEventType.CONFIRMED, MarketingConsentSource.EMAIL_LINK, contact.getConsentTextVersion(), null, meta);
        return new LinkResult(LinkOutcome.DONE, contact.getChannel());
    }

    /** Click on an unsubscribe link we sent. Always honoured, whatever the state. */
    public LinkResult unsubscribe(String token, RequestMeta meta) {
        Optional<MarketingContact> found = findByToken(token);
        if (found.isEmpty()) {
            return new LinkResult(LinkOutcome.INVALID, null);
        }
        MarketingContact contact = found.orElseThrow();
        if (contact.getStatus() == MarketingContactStatus.UNSUBSCRIBED) {
            return new LinkResult(LinkOutcome.ALREADY_DONE, contact.getChannel());
        }
        markUnsubscribed(contact, MarketingConsentSource.EMAIL_LINK, null, meta, null);
        return new LinkResult(LinkOutcome.DONE, contact.getChannel());
    }

    /**
     * Click on "Oui, je m'abonne" from the personal link of the past-customers e-mail. The click
     * from the mailbox proves the address, so the contact is subscribed directly. Someone who
     * unsubscribed is never re-subscribed by an old link.
     */
    public LinkResult rejoin(String token, String version, RequestMeta meta) {
        if (!ConsentTexts.isKnownVersion(version)) {
            return new LinkResult(LinkOutcome.INVALID, null);
        }
        Optional<RejoinTokenCodec.Payload> payload = rejoinTokens.decode(token);
        if (payload.isEmpty()) {
            return new LinkResult(LinkOutcome.INVALID, null);
        }
        LocalDate today = LocalDate.now(clock);
        if (payload.orElseThrow().issuedOn().plusDays(REJOIN_VALIDITY_DAYS).isBefore(today)) {
            return new LinkResult(LinkOutcome.EXPIRED, MarketingChannel.EMAIL);
        }
        String email = normalizeEmail(payload.orElseThrow().email());
        if (email == null) {
            return new LinkResult(LinkOutcome.INVALID, null);
        }
        Instant now = clock.instant();
        Optional<MarketingContact> existing = contactRepository.findOneByChannelAndAddress(MarketingChannel.EMAIL, email);
        if (existing.isPresent()) {
            MarketingContact contact = existing.orElseThrow();
            if (contact.getStatus() == MarketingContactStatus.SUBSCRIBED) {
                return new LinkResult(LinkOutcome.ALREADY_DONE, MarketingChannel.EMAIL);
            }
            if (contact.getStatus() == MarketingContactStatus.UNSUBSCRIBED) {
                return new LinkResult(LinkOutcome.REFUSED, MarketingChannel.EMAIL);
            }
            contact.setStatus(MarketingContactStatus.SUBSCRIBED);
            contact.setConfirmedAt(now);
            contact.setUpdatedAt(now);
            contactRepository.save(contact);
            journal(contact, MarketingConsentEventType.CONFIRMED, MarketingConsentSource.REPERMISSION, version, null, meta);
            return new LinkResult(LinkOutcome.DONE, MarketingChannel.EMAIL);
        }
        MarketingContact contact = new MarketingContact();
        contact.setChannel(MarketingChannel.EMAIL);
        contact.setAddress(email);
        contact.setStatus(MarketingContactStatus.SUBSCRIBED);
        contact.setSource(MarketingConsentSource.REPERMISSION);
        contact.setConsentTextVersion(version);
        contact.setToken(newToken());
        contact.setConsentedAt(now);
        contact.setConfirmedAt(now);
        contact.setCreatedAt(now);
        contact.setUpdatedAt(now);
        contact = contactRepository.save(contact);
        journal(contact, MarketingConsentEventType.SUBSCRIBED, MarketingConsentSource.REPERMISSION, version, "link of " + payload.orElseThrow().issuedOn(), meta);
        return new LinkResult(LinkOutcome.DONE, MarketingChannel.EMAIL);
    }

    /** Personal link for the past-customers export. */
    public String rejoinLink(String email, LocalDate issuedOn) {
        return link("/newsletter/rejoindre", rejoinTokens.encode(email, issuedOn));
    }

    public void markUnsubscribed(MarketingContact contact, MarketingConsentSource source, String detail, RequestMeta meta, String by) {
        Instant now = clock.instant();
        contact.setStatus(MarketingContactStatus.UNSUBSCRIBED);
        contact.setUnsubscribedAt(now);
        contact.setUpdatedAt(now);
        contactRepository.save(contact);
        journal(contact, MarketingConsentEventType.UNSUBSCRIBED, source, null, detail, meta, by);
    }

    private Order verifiedOrder(String orderUniqueId, String phone) {
        if (!StringUtils.hasText(orderUniqueId) || !StringUtils.hasText(phone)) {
            throw new NewsletterRejectedException("missing order proof");
        }
        Order order = orderRepository
            .findByUniqueIdAndActiveTrue(orderUniqueId.trim())
            .orElseThrow(() -> new NewsletterRejectedException("unknown order"));
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new NewsletterRejectedException("cancelled order");
        }
        if (order.getCreatedAt() == null || order.getCreatedAt().toInstant().plus(ORDER_WINDOW).isBefore(clock.instant())) {
            throw new NewsletterRejectedException("order too old");
        }
        String expected = lastNineDigits(order.getPhone());
        if (expected.length() < 9 || !expected.equals(lastNineDigits(phone))) {
            throw new NewsletterRejectedException("phone mismatch");
        }
        return order;
    }

    private Optional<MarketingContact> findByToken(String token) {
        if (!StringUtils.hasText(token) || token.length() > 64) {
            return Optional.empty();
        }
        return contactRepository.findOneByToken(token.trim());
    }

    private void journal(MarketingContact contact, MarketingConsentEventType type, MarketingConsentSource source, String version, String detail, RequestMeta meta) {
        journal(contact, type, source, version, detail, meta, null);
    }

    public void journal(
        MarketingContact contact,
        MarketingConsentEventType type,
        MarketingConsentSource source,
        String version,
        String detail,
        RequestMeta meta,
        String by
    ) {
        eventRepository.save(
            new MarketingConsentEvent(
                contact.getId(),
                type,
                source,
                version,
                truncate(detail, 255),
                meta != null ? truncate(meta.ip(), 64) : null,
                meta != null ? truncate(meta.userAgent(), 400) : null,
                clock.instant(),
                by
            )
        );
    }

    private String link(String path, String token) {
        String base = properties.getShopUrl() == null ? "" : properties.getShopUrl().replaceAll("/+$", "");
        return base + path + "?t=" + token;
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String normalizeEmail(String email) {
        if (email == null) {
            return null;
        }
        String value = email.trim().toLowerCase(Locale.ROOT);
        return value.length() <= 254 && EMAIL.matcher(value).matches() ? value : null;
    }

    static String lastNineDigits(String phone) {
        if (phone == null) {
            return "";
        }
        String digits = phone.replaceAll("\\D", "");
        return digits.length() > 9 ? digits.substring(digits.length() - 9) : digits;
    }

    /** "Amina Benali Kaci" → ["Amina", "Benali Kaci"]. */
    static String[] splitName(String fullName) {
        if (!StringUtils.hasText(fullName)) {
            return new String[] { null, null };
        }
        String trimmed = fullName.trim().replaceAll("\\s+", " ");
        int space = trimmed.indexOf(' ');
        if (space < 0) {
            return new String[] { truncate(trimmed, 100), null };
        }
        return new String[] { truncate(trimmed.substring(0, space), 100), truncate(trimmed.substring(space + 1), 150) };
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
