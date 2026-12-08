package com.oussamabenberkane.espritlivre.service.newsletter;

import com.oussamabenberkane.espritlivre.domain.MarketingContact;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingChannel;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingConsentEventType;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingConsentSource;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingContactStatus;
import com.oussamabenberkane.espritlivre.repository.MarketingConsentEventRepository;
import com.oussamabenberkane.espritlivre.repository.MarketingContactRepository;
import com.oussamabenberkane.espritlivre.security.SecurityUtils;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.AdminAction;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.ChannelCounts;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.ContactRow;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.EventRow;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.ImportResult;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.Overview;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.WeekPoint;
import jakarta.persistence.criteria.Predicate;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Admin side of the consent register: figures, list, manual changes, exports for the sending tools. */
@Service
@Transactional
public class NewsletterAdminService {

    static final ZoneId ZONE = ZoneId.of("Africa/Algiers");
    private static final int WEEKS = 12;
    private static final int MAX_IMPORT_LINES = 200_000;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZONE);

    private final MarketingContactRepository contactRepository;
    private final MarketingConsentEventRepository eventRepository;
    private final NewsletterService newsletterService;
    private final Clock clock;

    @Autowired // two constructors (the other takes a Clock, for tests): tell Spring which one to use
    public NewsletterAdminService(
        MarketingContactRepository contactRepository,
        MarketingConsentEventRepository eventRepository,
        NewsletterService newsletterService
    ) {
        this(contactRepository, eventRepository, newsletterService, Clock.systemUTC());
    }

    NewsletterAdminService(
        MarketingContactRepository contactRepository,
        MarketingConsentEventRepository eventRepository,
        NewsletterService newsletterService,
        Clock clock
    ) {
        this.contactRepository = contactRepository;
        this.eventRepository = eventRepository;
        this.newsletterService = newsletterService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        Map<MarketingChannel, Map<MarketingContactStatus, Long>> counts = new EnumMap<>(MarketingChannel.class);
        for (MarketingContactRepository.StatusCount row : contactRepository.countByChannelAndStatus()) {
            counts.computeIfAbsent(row.getChannel(), c -> new EnumMap<>(MarketingContactStatus.class)).put(row.getStatus(), row.getTotal());
        }
        Map<LocalDate, long[]> weeks = new TreeMap<>();
        LocalDate thisWeek = LocalDate.now(clock.withZone(ZONE)).with(java.time.DayOfWeek.MONDAY);
        for (int i = WEEKS - 1; i >= 0; i--) {
            weeks.put(thisWeek.minusWeeks(i), new long[2]);
        }
        for (MarketingContactRepository.WeeklySignups row : contactRepository.weeklySignups(WEEKS)) {
            long[] slot = weeks.get(LocalDate.parse(row.getWeekStart()));
            if (slot != null) {
                slot["EMAIL".equals(row.getChannel()) ? 0 : 1] += row.getTotal().longValue();
            }
        }
        List<WeekPoint> points = weeks.entrySet().stream().map(e -> new WeekPoint(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();
        return new Overview(
            channelCounts(counts.get(MarketingChannel.EMAIL)),
            channelCounts(counts.get(MarketingChannel.WHATSAPP)),
            contactRepository.findPastCustomersToAsk().size(),
            points
        );
    }

    private static ChannelCounts channelCounts(Map<MarketingContactStatus, Long> byStatus) {
        if (byStatus == null) {
            return new ChannelCounts(0, 0, 0);
        }
        return new ChannelCounts(
            byStatus.getOrDefault(MarketingContactStatus.SUBSCRIBED, 0L),
            byStatus.getOrDefault(MarketingContactStatus.PENDING, 0L),
            byStatus.getOrDefault(MarketingContactStatus.UNSUBSCRIBED, 0L)
        );
    }

    @Transactional(readOnly = true)
    public Page<ContactRow> contacts(MarketingChannel channel, MarketingContactStatus status, String search, Boolean phoneEdited, Pageable pageable) {
        Specification<MarketingContact> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (channel != null) {
                where.add(cb.equal(root.get("channel"), channel));
            }
            if (status != null) {
                where.add(cb.equal(root.get("status"), status));
            }
            if (Boolean.TRUE.equals(phoneEdited)) {
                where.add(cb.isTrue(root.get("phoneEdited")));
            }
            if (StringUtils.hasText(search)) {
                String like = "%" + search.trim().toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
                String digits = search.replaceAll("\\D", "");
                List<Predicate> any = new ArrayList<>();
                any.add(cb.like(cb.lower(root.get("address")), like));
                any.add(cb.like(cb.lower(root.get("firstName")), like));
                any.add(cb.like(cb.lower(root.get("lastName")), like));
                any.add(cb.like(cb.lower(root.get("orderUniqueId")), like));
                if (digits.length() >= 6) {
                    String tail = digits.length() > 9 ? digits.substring(digits.length() - 9) : digits;
                    any.add(cb.like(root.get("address"), "%" + tail + "%"));
                }
                where.add(cb.or(any.toArray(Predicate[]::new)));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
        return contactRepository.findAll(spec, pageable).map(NewsletterAdminService::toRow);
    }

    @Transactional(readOnly = true)
    public List<EventRow> events(Long contactId) {
        return eventRepository
            .findAllByContactIdOrderByCreatedAtAsc(contactId)
            .stream()
            .map(e -> new EventRow(e.getEvent(), e.getSource(), e.getConsentTextVersion(), e.getDetail(), e.getIp(), e.getUserAgent(), e.getCreatedAt(), e.getCreatedBy()))
            .toList();
    }

    /**
     * Unsubscribe anyone, or confirm a WhatsApp number the customer typed (checked by phone during
     * the order call). Subscribing an e-mail by hand is impossible: it takes the customer's click.
     */
    public ContactRow changeStatus(Long id, AdminAction action) {
        MarketingContact contact = contactRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("contact not found"));
        String by = SecurityUtils.getCurrentUserLogin().orElse("admin");
        if (action == AdminAction.UNSUBSCRIBE) {
            if (contact.getStatus() != MarketingContactStatus.UNSUBSCRIBED) {
                newsletterService.markUnsubscribed(contact, MarketingConsentSource.ADMIN, "unsubscribed by an admin", null, by);
            }
        } else if (action == AdminAction.CONFIRM_WHATSAPP) {
            if (contact.getChannel() != MarketingChannel.WHATSAPP || contact.getStatus() != MarketingContactStatus.PENDING) {
                throw new IllegalStateException("only a pending WhatsApp number can be confirmed");
            }
            Instant now = clock.instant();
            contact.setStatus(MarketingContactStatus.SUBSCRIBED);
            contact.setConfirmedAt(now);
            contact.setUpdatedAt(now);
            contactRepository.save(contact);
            newsletterService.journal(
                contact,
                MarketingConsentEventType.ADMIN_CHANGE,
                MarketingConsentSource.ADMIN,
                contact.getConsentTextVersion(),
                "number confirmed by phone",
                null,
                by
            );
        }
        return toRow(contact);
    }

    // ---------- exports (";" separated, UTF-8 with BOM so Excel opens accents correctly) ----------

    /** Confirmed e-mail subscribers, columns understood by Brevo and Klaviyo imports. */
    @Transactional(readOnly = true)
    public String exportEmail() {
        StringBuilder csv = header("EMAIL;PRENOM;NOM;DATE_CONSENTEMENT;SOURCE;VERSION_TEXTE");
        for (MarketingContact c : subscribed(MarketingChannel.EMAIL)) {
            row(csv, c.getAddress(), c.getFirstName(), c.getLastName(), date(c.getConfirmedAt() != null ? c.getConfirmedAt() : c.getConsentedAt()), c.getSource().name(), c.getConsentTextVersion());
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public String exportWhatsapp() {
        StringBuilder csv = header("TELEPHONE;PRENOM;NOM;DATE_CONSENTEMENT;COMMANDE");
        for (MarketingContact c : subscribed(MarketingChannel.WHATSAPP)) {
            row(csv, c.getAddress(), c.getFirstName(), c.getLastName(), date(c.getConsentedAt()), c.getOrderUniqueId());
        }
        return csv.toString();
    }

    /** Every unsubscribed address: the suppression list to load into the sending tool. */
    @Transactional(readOnly = true)
    public String exportUnsubscribed() {
        StringBuilder csv = header("CANAL;ADRESSE;DATE_DESINSCRIPTION");
        for (MarketingChannel channel : MarketingChannel.values()) {
            for (MarketingContact c : contactRepository.findAllByChannelAndStatusOrderByConsentedAtAsc(channel, MarketingContactStatus.UNSUBSCRIBED)) {
                row(csv, channel.name(), c.getAddress(), date(c.getUnsubscribedAt()));
            }
        }
        return csv.toString();
    }

    /** Past customers never asked, each with a personal "subscribe me" link valid 60 days. */
    @Transactional(readOnly = true)
    public String exportPastCustomers() {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        StringBuilder csv = header("EMAIL;PRENOM;NOM;LIEN_INSCRIPTION");
        for (MarketingContactRepository.PastCustomer p : contactRepository.findPastCustomersToAsk()) {
            row(csv, p.getEmail(), p.getFirstName(), p.getLastName(), newsletterService.rejoinLink(p.getEmail(), today));
        }
        return csv.toString();
    }

    /**
     * Marks as unsubscribed the e-mails found in the unsubscribed export of Brevo or Klaviyo, so our
     * register and our exports stay right. The e-mail column is the one whose header contains "email".
     */
    public ImportResult importUnsubscribed(InputStream input) throws IOException {
        List<String> emails = readEmails(input);
        Map<String, MarketingContact> known = new java.util.HashMap<>();
        for (int i = 0; i < emails.size(); i += 1000) {
            contactRepository
                .findAllByChannelAndAddressIn(MarketingChannel.EMAIL, emails.subList(i, Math.min(emails.size(), i + 1000)))
                .forEach(c -> known.put(c.getAddress(), c));
        }
        String by = SecurityUtils.getCurrentUserLogin().orElse("admin");
        int done = 0;
        int already = 0;
        for (String email : emails) {
            MarketingContact c = known.get(email);
            if (c == null) {
                continue;
            }
            if (c.getStatus() == MarketingContactStatus.UNSUBSCRIBED) {
                already++;
            } else {
                newsletterService.markUnsubscribed(c, MarketingConsentSource.TOOL_IMPORT, "unsubscribed in the sending tool", null, by);
                done++;
            }
        }
        return new ImportResult(emails.size(), done, already, emails.size() - done - already);
    }

    static List<String> readEmails(InputStream input) throws IOException {
        Set<String> emails = new LinkedHashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String first = reader.readLine();
            if (first == null) {
                return List.of();
            }
            first = first.replace("﻿", "");
            char separator = first.chars().filter(ch -> ch == ';').count() >= first.chars().filter(ch -> ch == ',').count() ? ';' : ',';
            String[] headers = splitLine(first, separator);
            int column = -1;
            for (int i = 0; i < headers.length; i++) {
                if (headers[i].toLowerCase(Locale.ROOT).contains("email") || headers[i].toLowerCase(Locale.ROOT).contains("e-mail")) {
                    column = i;
                    break;
                }
            }
            if (column < 0) {
                // No header: one address per line.
                addEmail(emails, headers.length > 0 ? headers[0] : null);
                column = 0;
            }
            String line;
            int lines = 0;
            while ((line = reader.readLine()) != null && lines++ < MAX_IMPORT_LINES) {
                String[] cells = splitLine(line, separator);
                if (cells.length > column) {
                    addEmail(emails, cells[column]);
                }
            }
        }
        return new ArrayList<>(emails);
    }

    private static void addEmail(Set<String> emails, String cell) {
        String email = NewsletterService.normalizeEmail(cell == null ? null : cell.replace("\"", ""));
        if (email != null) {
            emails.add(email);
        }
    }

    private static String[] splitLine(String line, char separator) {
        return line.split(Pattern.quote(String.valueOf(separator)), -1);
    }

    private List<MarketingContact> subscribed(MarketingChannel channel) {
        return contactRepository.findAllByChannelAndStatusOrderByConsentedAtAsc(channel, MarketingContactStatus.SUBSCRIBED);
    }

    private static StringBuilder header(String columns) {
        return new StringBuilder("﻿").append(columns).append("\r\n");
    }

    private static void row(StringBuilder csv, String... cells) {
        csv.append(java.util.Arrays.stream(cells).map(NewsletterAdminService::cell).collect(Collectors.joining(";"))).append("\r\n");
    }

    /** Quotes when needed, and defuses spreadsheet formulas (a name starting with "=" stays text). */
    static String cell(String value) {
        if (value == null) {
            return "";
        }
        String v = value;
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0 && !v.matches("^\\+\\d+$")) {
            v = "'" + v;
        }
        if (v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r") || v.contains(",")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    private static String date(Instant instant) {
        return instant == null ? "" : DATE.format(instant);
    }

    private static ContactRow toRow(MarketingContact c) {
        return new ContactRow(
            c.getId(),
            c.getChannel(),
            c.getAddress(),
            c.getStatus(),
            c.getFirstName(),
            c.getLastName(),
            c.getSource(),
            c.getConsentTextVersion(),
            c.getOrderUniqueId(),
            c.isPhoneEdited(),
            c.getConsentedAt(),
            c.getConfirmedAt(),
            c.getUnsubscribedAt()
        );
    }
}
