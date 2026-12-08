package com.oussamabenberkane.espritlivre.service.newsletter;

import com.oussamabenberkane.espritlivre.config.ApplicationProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Personal "subscribe me" links for the one-off e-mail to past customers. The token carries the
 * e-mail address and the export day, encrypted and authenticated (AES-GCM), so the link reveals
 * nothing and cannot be forged or edited. No row is stored before the person clicks.
 */
@Component
public class RejoinTokenCodec {

    public record Payload(String email, LocalDate issuedOn) {}

    private static final Logger LOG = LoggerFactory.getLogger(RejoinTokenCodec.class);
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    @Autowired // two constructors (the other takes the secret directly, for tests): tell Spring which one to use
    public RejoinTokenCodec(ApplicationProperties properties) {
        this(secretOf(properties));
    }

    RejoinTokenCodec(String secret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(("newsletter-rejoin:" + secret).getBytes(StandardCharsets.UTF_8));
            this.key = new SecretKeySpec(digest, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String secretOf(ApplicationProperties properties) {
        String secret = properties.getNewsletter().getSecret();
        if (!StringUtils.hasText(secret)) {
            secret = properties.getBot().getSharedSecret();
        }
        if (!StringUtils.hasText(secret)) {
            LOG.warn("application.newsletter.secret is not set: past-customer links will stop working after a restart");
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            secret = Base64.getEncoder().encodeToString(bytes);
        }
        return secret;
    }

    public String encode(String email, LocalDate issuedOn) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = (issuedOn.toEpochDay() + "|" + email).getBytes(StandardCharsets.UTF_8);
            byte[] sealed = cipher.doFinal(plain);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot seal rejoin token", e);
        }
    }

    /** Empty when the token was not issued by us, was altered or is malformed. */
    public Optional<Payload> decode(String token) {
        if (!StringUtils.hasText(token) || token.length() > 400) {
            return Optional.empty();
        }
        try {
            byte[] raw = Base64.getUrlDecoder().decode(token);
            if (raw.length <= IV_BYTES) {
                return Optional.empty();
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES));
            String plain = new String(cipher.doFinal(raw, IV_BYTES, raw.length - IV_BYTES), StandardCharsets.UTF_8);
            int bar = plain.indexOf('|');
            if (bar < 1) {
                return Optional.empty();
            }
            return Optional.of(new Payload(plain.substring(bar + 1), LocalDate.ofEpochDay(Long.parseLong(plain.substring(0, bar)))));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
