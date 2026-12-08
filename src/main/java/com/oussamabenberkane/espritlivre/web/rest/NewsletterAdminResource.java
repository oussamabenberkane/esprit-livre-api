package com.oussamabenberkane.espritlivre.web.rest;

import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingChannel;
import com.oussamabenberkane.espritlivre.domain.enumeration.MarketingContactStatus;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.AdminStatusRequest;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.ContactRow;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.EventRow;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.ImportResult;
import com.oussamabenberkane.espritlivre.service.dto.newsletter.Newsletter.Overview;
import com.oussamabenberkane.espritlivre.service.newsletter.NewsletterAdminService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Admin "Abonnés" page: consent register figures, list, manual changes and exports. */
@RestController
@RequestMapping("/api/admin/newsletter")
public class NewsletterAdminResource {

    private static final ZoneId ZONE = ZoneId.of("Africa/Algiers");

    private final NewsletterAdminService adminService;

    public NewsletterAdminResource(NewsletterAdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/overview")
    public Overview overview() {
        return adminService.overview();
    }

    @GetMapping("/contacts")
    public Page<ContactRow> contacts(
        @RequestParam(required = false) MarketingChannel channel,
        @RequestParam(required = false) MarketingContactStatus status,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) Boolean phoneEdited,
        @ParameterObject @PageableDefault(size = 20, sort = "consentedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return adminService.contacts(channel, status, search, phoneEdited, pageable);
    }

    @GetMapping("/contacts/{id}/events")
    public List<EventRow> events(@PathVariable Long id) {
        return adminService.events(id);
    }

    @PutMapping("/contacts/{id}/status")
    public ContactRow changeStatus(@PathVariable Long id, @RequestBody AdminStatusRequest request) {
        return adminService.changeStatus(id, request.action());
    }

    @GetMapping("/export/email.csv")
    public ResponseEntity<byte[]> exportEmail() {
        return csv("abonnes-email", adminService.exportEmail());
    }

    @GetMapping("/export/whatsapp.csv")
    public ResponseEntity<byte[]> exportWhatsapp() {
        return csv("abonnes-whatsapp", adminService.exportWhatsapp());
    }

    @GetMapping("/export/unsubscribed.csv")
    public ResponseEntity<byte[]> exportUnsubscribed() {
        return csv("desabonnes", adminService.exportUnsubscribed());
    }

    @GetMapping("/export/repermission.csv")
    public ResponseEntity<byte[]> exportPastCustomers() {
        return csv("anciens-clients-a-solliciter", adminService.exportPastCustomers());
    }

    @PostMapping(value = "/import/unsubscribed", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportResult importUnsubscribed(@RequestPart("file") MultipartFile file) throws IOException {
        return adminService.importUnsubscribed(file.getInputStream());
    }

    @ExceptionHandler({ IllegalArgumentException.class, IllegalStateException.class })
    public ResponseEntity<String> badRequest(RuntimeException e) {
        return ResponseEntity.badRequest().body(e.getMessage());
    }

    private static ResponseEntity<byte[]> csv(String name, String body) {
        return ResponseEntity.ok()
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "-" + LocalDate.now(ZONE) + ".csv\"")
            .body(body.getBytes(StandardCharsets.UTF_8));
    }
}
