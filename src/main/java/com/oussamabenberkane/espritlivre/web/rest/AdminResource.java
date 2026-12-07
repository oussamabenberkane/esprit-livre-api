package com.oussamabenberkane.espritlivre.web.rest;

import com.oussamabenberkane.espritlivre.security.SecurityUtils;
import com.oussamabenberkane.espritlivre.service.AppUserService;
import com.oussamabenberkane.espritlivre.service.CustomerOrderService;
import com.oussamabenberkane.espritlivre.service.FileStorageService;
import com.oussamabenberkane.espritlivre.service.ImageMigrationService;
import com.oussamabenberkane.espritlivre.service.dto.AppUserDTO;
import com.oussamabenberkane.espritlivre.service.dto.MigrationStatusDTO;
import com.oussamabenberkane.espritlivre.service.dto.PasswordChangeDTO;
import com.oussamabenberkane.espritlivre.service.dto.customer.CustomerOrderDTO;
import com.oussamabenberkane.espritlivre.web.rest.errors.BadRequestAlertException;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST controller for admin-only operations.
 */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminResource {

    private static final Logger LOG = LoggerFactory.getLogger(AdminResource.class);

    private final AppUserService appUserService;

    private final FileStorageService fileStorageService;

    private final ImageMigrationService imageMigrationService;

    private final CustomerOrderService customerOrderService;

    public AdminResource(
        AppUserService appUserService,
        FileStorageService fileStorageService,
        ImageMigrationService imageMigrationService,
        CustomerOrderService customerOrderService
    ) {
        this.appUserService = appUserService;
        this.fileStorageService = fileStorageService;
        this.imageMigrationService = imageMigrationService;
        this.customerOrderService = customerOrderService;
    }

    /**
     * {@code GET  /admin/users} : Get all non-admin users (admin only).
     *
     * @param active Optional filter for active/inactive users (null = all users).
     * @param search Optional free-text search across login, name, email and phone.
     * @param pageable Pagination and sorting information.
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the list of users in body.
     */
    @GetMapping("/users")
    public ResponseEntity<Page<AppUserDTO>> getAllUsers(
        @RequestParam(required = false) Boolean active,
        @RequestParam(required = false) String search,
        Pageable pageable
    ) {
        LOG.debug("REST request to get all non-admin users with active filter: {} and search: {}", active, search);
        Page<AppUserDTO> page = appUserService.getAllNonAdminUsers(active, search, pageable);
        return ResponseEntity.ok(page);
    }

    /**
     * {@code GET  /admin/users/{id}/orders} : The orders of a customer account, most recent first,
     * with their books. Includes guest orders placed with the account's phone number or e-mail.
     *
     * @param id the id of the user.
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the orders in body.
     */
    @GetMapping("/users/{id}/orders")
    public ResponseEntity<List<CustomerOrderDTO>> getUserOrders(@PathVariable String id) {
        LOG.debug("REST request to get the orders of user {}", id);
        return ResponseEntity.ok(customerOrderService.ordersOf(id));
    }

    /**
     * {@code PATCH  /admin/users/{id}/toggle} : Toggle user activation status (admin only).
     *
     * @param id the id of the user to toggle.
     * @return the {@link ResponseEntity} with status {@code 204 (NO_CONTENT)}.
     */
    @PatchMapping("/users/{id}/toggle")
    public ResponseEntity<Void> toggleUserActivation(@PathVariable String id) {
        LOG.debug("REST request to toggle user activation for ID: {}", id);
        appUserService.toggleUserActivation(id);
        return ResponseEntity.noContent().build();
    }

    /**
     * {@code GET  /admin/users/export} : Export non-admin users to Excel (admin only).
     * Honors the same active/search filters as the listing so the export matches the current view.
     *
     * @param active Optional filter for active/inactive users (null = all users).
     * @param search Optional free-text search across login, name, email and phone.
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the Excel file as a byte array.
     */
    @GetMapping("/users/export")
    public ResponseEntity<Resource> exportUsers(
        @RequestParam(required = false) Boolean active,
        @RequestParam(required = false) String search
    ) {
        LOG.debug("REST request to export non-admin users to Excel with active filter: {} and search: {}", active, search);

        try {
            byte[] excelData = appUserService.exportUsersToExcel(active, search);

            // Generate filename with current timestamp
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String filename = "users_export_" + timestamp + ".xlsx";

            ByteArrayResource resource = new ByteArrayResource(excelData);

            return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(excelData.length)
                .body(resource);
        } catch (IOException e) {
            LOG.error("Failed to export users to Excel", e);
            throw new BadRequestAlertException("Failed to export users", "admin", "exportfailed");
        }
    }

    /**
     * {@code GET  /admin/profile} : Get current admin profile.
     *
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the admin profile in body.
     */
    @GetMapping("/profile")
    public ResponseEntity<AppUserDTO> getAdminProfile() {
        LOG.debug("REST request to get current admin profile");

        String login = SecurityUtils.getCurrentUserLogin()
            .orElseThrow(() -> new BadRequestAlertException("User not found", "admin", "usernotfound"));

        AppUserDTO profile = appUserService.getAppUserProfile(login);
        return ResponseEntity.ok(profile);
    }

    /**
     * {@code PUT  /admin/profile} : Update current admin profile.
     * Admin can only update firstName, lastName, email, and profile picture.
     *
     * @param appUserDTO the updated profile information.
     * @param profilePicture the optional profile picture file.
     * @return the {@link ResponseEntity} with status {@code 200 (OK)}.
     */
    @PutMapping(value = "/profile", consumes = "multipart/form-data")
    public ResponseEntity<Void> updateAdminProfile(
        @RequestPart("admin") @Valid AppUserDTO appUserDTO,
        @RequestPart(value = "profilePicture", required = false) MultipartFile profilePicture
    ) {
        LOG.debug("REST request to update admin profile : {}", appUserDTO);

        appUserService.updateAdminProfile(appUserDTO, profilePicture);
        return ResponseEntity.ok().build();
    }

    /**
     * {@code GET  /admin/picture} : Get the current admin's profile picture.
     * This endpoint requires admin authentication.
     *
     * @return the {@link ResponseEntity} with the image file.
     */
    @GetMapping("/picture")
    public ResponseEntity<Resource> getAdminPicture() {
        String login = SecurityUtils.getCurrentUserLogin()
            .orElseThrow(() -> new BadRequestAlertException("User not found", "admin", "usernotfound"));

        LOG.debug("REST request to get admin picture for : {}", login);

        AppUserDTO adminDTO = appUserService.getAppUserProfile(login);
        if (adminDTO == null) {
            return loadPlaceholder();
        }

        String imageUrl = adminDTO.getImageUrl();
        if (imageUrl == null || imageUrl.isEmpty()) {
            return loadPlaceholder();
        }

        try {
            Resource resource = fileStorageService.loadImageAsResource(imageUrl);
            String contentType = fileStorageService.getImageContentType(imageUrl);

            return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + resource.getFilename() + "\"")
                .body(resource);
        } catch (IOException e) {
            LOG.warn("Failed to load admin picture: {}, returning placeholder", imageUrl, e);
            return loadPlaceholder();
        }
    }

    /**
     * {@code POST  /admin/password} : Change admin password.
     * Validates the current password and updates to the new password via Keycloak.
     *
     * @param passwordChangeDTO the DTO containing current and new passwords.
     * @return the {@link ResponseEntity} with status {@code 204 (NO_CONTENT)}.
     */
    @PostMapping("/password")
    public ResponseEntity<Void> changeAdminPassword(@Valid @RequestBody PasswordChangeDTO passwordChangeDTO) {
        LOG.debug("REST request to change admin password");
        appUserService.changeAdminPassword(passwordChangeDTO);
        return ResponseEntity.noContent().build();
    }

    /**
     * {@code POST  /admin/images/migrate} : Start image migration to WebP format.
     * This is an asynchronous operation. Use the status endpoint to track progress.
     *
     * @return the {@link ResponseEntity} with status {@code 202 (ACCEPTED)} if migration started,
     *         or {@code 409 (CONFLICT)} if migration is already in progress.
     */
    @PostMapping("/images/migrate")
    public ResponseEntity<MigrationStatusDTO> startImageMigration() {
        LOG.debug("REST request to start image migration to WebP");

        if (imageMigrationService.isMigrationInProgress()) {
            LOG.warn("Migration already in progress");
            return ResponseEntity.status(409).body(imageMigrationService.getStatus());
        }

        imageMigrationService.startMigration();
        return ResponseEntity.accepted().body(imageMigrationService.getStatus());
    }

    /**
     * {@code GET  /admin/images/migration-status} : Get the current image migration status.
     *
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the migration status in body.
     */
    @GetMapping("/images/migration-status")
    public ResponseEntity<MigrationStatusDTO> getMigrationStatus() {
        LOG.debug("REST request to get image migration status");
        return ResponseEntity.ok(imageMigrationService.getStatus());
    }

    /**
     * Load and return the default placeholder image.
     *
     * @return the {@link ResponseEntity} with the placeholder image.
     */
    private ResponseEntity<Resource> loadPlaceholder() {
        try {
            Resource resource = fileStorageService.loadPlaceholderImage();

            return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(fileStorageService.getPlaceholderContentType()))
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + fileStorageService.getPlaceholderFilename() + "\"")
                .body(resource);
        } catch (IOException e) {
            LOG.warn("Failed to load placeholder image", e);
            return ResponseEntity.notFound().build();
        }
    }
}
