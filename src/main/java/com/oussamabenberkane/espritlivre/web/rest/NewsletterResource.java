package com.oussamabenberkane.espritlivre.web.rest;

import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.ContactsState;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.LinkResult;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.OrderProof;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.RequestMeta;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.SubscribeRequest;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.TokenRequest;
import com.oussamabenberkane.espritlivre.service.newsletter.ConsentTexts;
import com.oussamabenberkane.espritlivre.service.newsletter.NewsletterRejectedException;
import com.oussamabenberkane.espritlivre.service.newsletter.NewsletterService;
import com.oussamabenberkane.espritlivre.service.newsletter.PublicRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public newsletter routes used by the storefront: thank-you page and the pages opened from
 * e-mail links. Errors never say whether an order, a number or an address exists.
 */
@RestController
@RequestMapping("/api/newsletter")
public class NewsletterResource {

    private static final Logger LOG = LoggerFactory.getLogger(NewsletterResource.class);
    private static final Duration WINDOW = Duration.ofMinutes(10);

    private final NewsletterService newsletterService;
    private final PublicRateLimiter rateLimiter;

    public NewsletterResource(NewsletterService newsletterService, PublicRateLimiter rateLimiter) {
        this.newsletterService = newsletterService;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/consent-text")
    public ConsentTexts.Texts consentText(@RequestParam(defaultValue = "fr") String lang) {
        return ConsentTexts.current(lang);
    }

    @PostMapping("/status")
    public ResponseEntity<ContactsState> status(@RequestBody OrderProof proof, HttpServletRequest http) {
        if (!allowed(http, "status", 30)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok(newsletterService.state(proof));
    }

    @PostMapping("/subscribe")
    public ResponseEntity<ContactsState> subscribe(@RequestBody SubscribeRequest request, HttpServletRequest http) {
        if (!allowed(http, "subscribe", 10)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok(newsletterService.subscribe(request, meta(http)));
    }

    @PostMapping("/confirm")
    public ResponseEntity<LinkResult> confirm(@RequestBody TokenRequest request, HttpServletRequest http) {
        if (!allowed(http, "link", 30)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok(newsletterService.confirm(request.token(), meta(http)));
    }

    @PostMapping("/unsubscribe")
    public ResponseEntity<LinkResult> unsubscribe(@RequestBody TokenRequest request, HttpServletRequest http) {
        if (!allowed(http, "link", 30)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok(newsletterService.unsubscribe(request.token(), meta(http)));
    }

    @PostMapping("/rejoin")
    public ResponseEntity<LinkResult> rejoin(@RequestBody TokenRequest request, HttpServletRequest http) {
        if (!allowed(http, "link", 30)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok(newsletterService.rejoin(request.token(), request.version(), meta(http)));
    }

    @ExceptionHandler(NewsletterRejectedException.class)
    public ResponseEntity<Void> rejected(NewsletterRejectedException e) {
        LOG.debug("Newsletter request rejected: {}", e.getMessage());
        return ResponseEntity.badRequest().build();
    }

    private boolean allowed(HttpServletRequest http, String action, int max) {
        return rateLimiter.tryAcquire(action + "|" + clientIp(http), max, WINDOW);
    }

    private static RequestMeta meta(HttpServletRequest http) {
        return new RequestMeta(clientIp(http), http.getHeader("User-Agent"));
    }

    /** nginx sets X-Real-IP / X-Forwarded-For; the first address is the visitor. */
    static String clientIp(HttpServletRequest http) {
        String realIp = http.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp)) {
            return realIp.trim();
        }
        String xff = http.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(xff)) {
            return xff.split(",")[0].trim();
        }
        return http.getRemoteAddr();
    }
}
