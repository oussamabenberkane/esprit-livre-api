package com.oussamabenberkane.espritlivre.service.newsletter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.ContactsState;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.LinkOutcome;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.RequestMeta;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.SubscribeRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Consent rules of the newsletter register. Pure Mockito, fixed clock. */
@ExtendWith(MockitoExtension.class)
class NewsletterServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
    private static final RequestMeta META = new RequestMeta("1.2.3.4", "test-agent");
    private static final String V = ConsentTexts.CURRENT_VERSION;

    @Mock
    private MarketingContactRepository contactRepository;

    @Mock
    private MarketingConsentEventRepository eventRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private MailService mailService;

    private final RejoinTokenCodec codec = new RejoinTokenCodec("test-secret");
    private NewsletterService service;
    private final AtomicLong ids = new AtomicLong(100);

    @BeforeEach
    void setUp() {
        ApplicationProperties properties = new ApplicationProperties();
        properties.setShopUrl("https://shop.test/");
        service = new NewsletterService(contactRepository, eventRepository, orderRepository, mailService, codec, properties, Clock.fixed(NOW, ZoneOffset.UTC));
        lenient()
            .when(contactRepository.save(any(MarketingContact.class)))
            .thenAnswer(inv -> {
                MarketingContact c = inv.getArgument(0);
                if (c.getId() == null) {
                    c.setId(ids.incrementAndGet());
                }
                return c;
            });
        lenient().when(contactRepository.findOneByChannelAndAddress(any(), anyString())).thenReturn(Optional.empty());
    }

    private Order order(Instant createdAt) {
        Order order = new Order().uniqueId("EL-2412").phone("0550123456").fullName("Amina Benali Kaci").email("amina@example.com");
        order.setStatus(OrderStatus.PENDING);
        order.setActive(true);
        order.setCreatedAt(createdAt.atZone(ZoneOffset.UTC));
        when(orderRepository.findByUniqueIdAndActiveTrue("EL-2412")).thenReturn(Optional.of(order));
        return order;
    }

    private static SubscribeRequest whatsapp(String phoneTyped, String otherNumber) {
        return new SubscribeRequest("EL-2412", phoneTyped, true, otherNumber, null, V, "fr");
    }

    @Test
    void whatsappOneClick_subscribesTheOrderPhone() {
        order(NOW.minus(Duration.ofMinutes(2)));

        ContactsState state = service.subscribe(whatsapp("+213 550 12 34 56", null), META);

        assertThat(state.whatsapp()).isEqualTo(MarketingContactStatus.SUBSCRIBED);
        ArgumentCaptor<MarketingContact> saved = ArgumentCaptor.forClass(MarketingContact.class);
        verify(contactRepository).save(saved.capture());
        MarketingContact c = saved.getValue();
        assertThat(c.getAddress()).isEqualTo("+213550123456");
        assertThat(c.getFirstName()).isEqualTo("Amina");
        assertThat(c.getLastName()).isEqualTo("Benali Kaci");
        assertThat(c.getSource()).isEqualTo(MarketingConsentSource.THANK_YOU);
        assertThat(c.getConsentTextVersion()).isEqualTo(V);
        assertThat(c.getOrderUniqueId()).isEqualTo("EL-2412");
        assertThat(c.isPhoneEdited()).isFalse();
        ArgumentCaptor<MarketingConsentEvent> event = ArgumentCaptor.forClass(MarketingConsentEvent.class);
        verify(eventRepository).save(event.capture());
        assertThat(event.getValue().getEvent()).isEqualTo(MarketingConsentEventType.SUBSCRIBED);
        assertThat(event.getValue().getIp()).isEqualTo("1.2.3.4");
        verify(mailService, never()).sendNewsletterConfirmation(anyString(), any(), anyString(), anyString(), any());
    }

    @Test
    void changedWhatsappNumber_waitsForTheTeamToConfirm() {
        order(NOW.minus(Duration.ofMinutes(2)));

        ContactsState state = service.subscribe(whatsapp("0550123456", "0661 22 33 44"), META);

        assertThat(state.whatsapp()).isEqualTo(MarketingContactStatus.PENDING);
        assertThat(state.whatsappPhoneEdited()).isTrue();
    }

    @Test
    void wrongPhone_oldOrder_staleText_areRejected() {
        order(NOW.minus(Duration.ofMinutes(2)));
        assertThatThrownBy(() -> service.subscribe(whatsapp("0550999999", null), META)).isInstanceOf(NewsletterRejectedException.class);
        assertThatThrownBy(() -> service.subscribe(new SubscribeRequest("EL-2412", "0550123456", true, null, null, "old", "fr"), META)).isInstanceOf(
            NewsletterRejectedException.class
        );

        order(NOW.minus(Duration.ofHours(25)));
        assertThatThrownBy(() -> service.subscribe(whatsapp("0550123456", null), META)).isInstanceOf(NewsletterRejectedException.class);
        verify(contactRepository, never()).save(any());
    }

    @Test
    void notAMobileNumber_isRejected() {
        order(NOW.minus(Duration.ofMinutes(2)));
        assertThatThrownBy(() -> service.subscribe(whatsapp("0550123456", "021 12 34 56"), META)).isInstanceOf(NewsletterRejectedException.class);
    }

    @Test
    void email_isPendingUntilTheConfirmationClick() {
        order(NOW.minus(Duration.ofMinutes(2)));

        ContactsState state = service.subscribe(new SubscribeRequest("EL-2412", "0550123456", false, null, "  Amina@Example.com ", V, "fr"), META);

        assertThat(state.email()).isEqualTo(MarketingContactStatus.PENDING);
        assertThat(state.whatsapp()).isNull();
        verify(mailService).sendNewsletterConfirmation(eq("amina@example.com"), eq("Amina"), startsWith("https://shop.test/newsletter/confirmer?t="), startsWith("https://shop.test/newsletter/desabonnement?t="), eq("fr"));
    }

    @Test
    void alreadySubscribed_keepsTheOriginalProof() {
        order(NOW.minus(Duration.ofMinutes(2)));
        MarketingContact existing = contact(MarketingChannel.WHATSAPP, "+213550123456", MarketingContactStatus.SUBSCRIBED);
        existing.setOrderUniqueId("EL-0001");
        when(contactRepository.findOneByChannelAndAddress(MarketingChannel.WHATSAPP, "+213550123456")).thenReturn(Optional.of(existing));

        ContactsState state = service.subscribe(whatsapp("0550123456", null), META);

        assertThat(state.whatsapp()).isEqualTo(MarketingContactStatus.SUBSCRIBED);
        assertThat(existing.getOrderUniqueId()).isEqualTo("EL-0001");
        verify(contactRepository, never()).save(any());
    }

    @Test
    void confirm_withinSevenDays_subscribes_afterThat_expires() {
        MarketingContact fresh = contact(MarketingChannel.EMAIL, "a@b.dz", MarketingContactStatus.PENDING);
        fresh.setConfirmationSentAt(NOW.minus(Duration.ofDays(6)));
        when(contactRepository.findOneByToken("fresh")).thenReturn(Optional.of(fresh));
        MarketingContact old = contact(MarketingChannel.EMAIL, "c@d.dz", MarketingContactStatus.PENDING);
        old.setConfirmationSentAt(NOW.minus(Duration.ofDays(8)));
        when(contactRepository.findOneByToken("old")).thenReturn(Optional.of(old));

        assertThat(service.confirm("fresh", META).outcome()).isEqualTo(LinkOutcome.DONE);
        assertThat(fresh.getStatus()).isEqualTo(MarketingContactStatus.SUBSCRIBED);
        assertThat(fresh.getConfirmedAt()).isEqualTo(NOW);
        assertThat(service.confirm("old", META).outcome()).isEqualTo(LinkOutcome.EXPIRED);
        assertThat(old.getStatus()).isEqualTo(MarketingContactStatus.PENDING);
        assertThat(service.confirm("nope", META).outcome()).isEqualTo(LinkOutcome.INVALID);
    }

    @Test
    void unsubscribe_isAlwaysHonoured() {
        MarketingContact c = contact(MarketingChannel.EMAIL, "a@b.dz", MarketingContactStatus.SUBSCRIBED);
        when(contactRepository.findOneByToken("tok")).thenReturn(Optional.of(c));

        assertThat(service.unsubscribe("tok", META).outcome()).isEqualTo(LinkOutcome.DONE);
        assertThat(c.getStatus()).isEqualTo(MarketingContactStatus.UNSUBSCRIBED);
        assertThat(service.unsubscribe("tok", META).outcome()).isEqualTo(LinkOutcome.ALREADY_DONE);
    }

    @Test
    void rejoin_subscribesNewAddress_neverAnUnsubscribedOne() {
        String fresh = codec.encode("new@client.dz", LocalDate.of(2026, 12, 1));
        assertThat(service.rejoin(fresh, V, META).outcome()).isEqualTo(LinkOutcome.DONE);
        ArgumentCaptor<MarketingContact> saved = ArgumentCaptor.forClass(MarketingContact.class);
        verify(contactRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(MarketingContactStatus.SUBSCRIBED);
        assertThat(saved.getValue().getSource()).isEqualTo(MarketingConsentSource.REPERMISSION);

        MarketingContact gone = contact(MarketingChannel.EMAIL, "gone@client.dz", MarketingContactStatus.UNSUBSCRIBED);
        when(contactRepository.findOneByChannelAndAddress(MarketingChannel.EMAIL, "gone@client.dz")).thenReturn(Optional.of(gone));
        assertThat(service.rejoin(codec.encode("gone@client.dz", LocalDate.of(2026, 12, 1)), V, META).outcome()).isEqualTo(LinkOutcome.REFUSED);

        assertThat(service.rejoin(codec.encode("x@client.dz", LocalDate.of(2026, 9, 1)), V, META).outcome()).isEqualTo(LinkOutcome.EXPIRED);
        assertThat(service.rejoin(fresh.substring(0, fresh.length() - 2) + "AA", V, META).outcome()).isEqualTo(LinkOutcome.INVALID);
    }

    @Test
    void rejoinTokens_areOpaqueAndBoundToTheirKey() {
        String token = codec.encode("amina@example.com", LocalDate.of(2026, 12, 8));
        assertThat(token).doesNotContain("amina");
        assertThat(codec.decode(token)).map(RejoinTokenCodec.Payload::email).contains("amina@example.com");
        assertThat(new RejoinTokenCodec("other-secret").decode(token)).isEmpty();
    }

    private MarketingContact contact(MarketingChannel channel, String address, MarketingContactStatus status) {
        MarketingContact c = new MarketingContact();
        c.setId(ids.incrementAndGet());
        c.setChannel(channel);
        c.setAddress(address);
        c.setStatus(status);
        c.setSource(MarketingConsentSource.THANK_YOU);
        c.setConsentTextVersion(V);
        c.setConsentedAt(NOW.minus(Duration.ofDays(30)));
        c.setToken("t" + c.getId());
        return c;
    }
}
