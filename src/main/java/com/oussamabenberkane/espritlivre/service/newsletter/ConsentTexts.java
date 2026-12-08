package com.oussamabenberkane.espritlivre.service.newsletter;

import java.util.Locale;

/**
 * The exact consent wording shown to customers, versioned. The storefront displays these strings
 * as served here, and each consent stores the version it was given under, so what was shown and
 * what is proven are the same text. Change a wording: add a new version, never edit an old one.
 */
public final class ConsentTexts {

    public static final String CURRENT_VERSION = "2026-12-08-v1";

    /**
     * @param whatsappButton label of the one-click WhatsApp button (the number is shown under it)
     * @param emailButton label of the button that opens the e-mail field
     * @param emailSubmit label of the button that sends the e-mail address
     * @param notice information line shown under the buttons
     * @param rejoinButton label of the button on the page past customers reach from their e-mail
     */
    public record Texts(String version, String whatsappButton, String emailButton, String emailSubmit, String notice, String rejoinButton) {}

    private static final Texts FR = new Texts(
        CURRENT_VERSION,
        "Oui, je reçois les nouveautés sur WhatsApp",
        "Recevoir aussi par e-mail",
        "Recevoir par e-mail",
        "En acceptant, vous recevrez nos nouveautés et nos offres réservées aux clients, un message par semaine au plus. " +
        "Vous pouvez arrêter à tout moment : répondez STOP sur WhatsApp, ou cliquez sur le lien en bas de chaque e-mail.",
        "Oui, je reçois les nouveautés par e-mail"
    );

    private static final Texts EN = new Texts(
        CURRENT_VERSION,
        "Yes, send me new releases on WhatsApp",
        "Also receive them by e-mail",
        "Receive by e-mail",
        "By accepting, you will receive our new releases and customer-only offers, one message a week at most. " +
        "You can stop at any time: reply STOP on WhatsApp, or click the link at the bottom of any e-mail.",
        "Yes, send me new releases by e-mail"
    );

    private ConsentTexts() {}

    public static Texts current(String lang) {
        return lang != null && lang.toLowerCase(Locale.ROOT).startsWith("en") ? EN : FR;
    }

    public static boolean isKnownVersion(String version) {
        return CURRENT_VERSION.equals(version);
    }
}
