
package com.warmconnect.controller;

import com.warmconnect.dto.DonationRequest;
import com.warmconnect.dto.DonationStatusRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.service.DonationService;
import com.warmconnect.service.NotificationService;
import com.warmconnect.service.VolunteerManagementService;
import com.warmconnect.service.image.DonationImageService;
import com.warmconnect.service.image.ImageUploadResponse;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/donations")
public class DonationController {

    private final DonationService donationService;
    private final VolunteerManagementService volunteerService;
    private final DonationImageService donationImageService;
    private final NotificationService notificationService;

    public DonationController(
            DonationService donationService,
            VolunteerManagementService volunteerService,
            DonationImageService donationImageService,
            NotificationService notificationService) {
        this.donationService = donationService;
        this.volunteerService = volunteerService;
        this.donationImageService = donationImageService;
        this.notificationService = notificationService;
    }

    @PostMapping
    public ResponseEntity<Donation> registerDonation(
            Authentication authentication,
            @Valid @RequestBody DonationRequest request) {

        Donation donation = donationService.registerDonation(authentication.getName(), request);
        notificationService.donationCreated(donation);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(donation);
    }

    @GetMapping
    public ResponseEntity<List<Donation>> getAllDonations() {

        return ResponseEntity.ok(
                donationService.getAllDonations()
        );
    }

    @GetMapping("/mine")
    public ResponseEntity<List<Donation>> getMyDonations(
            Authentication authentication) {
        return ResponseEntity.ok(donationService.getDonationsForDonor(authentication.getName()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Donation> getDonation(
            @PathVariable String id,
            Authentication authentication) {
        return donationService.getDonationByIdForUser(
                        id, authentication.getName(), isAdmin(authentication))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.<Donation>notFound().build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<Donation> updateDonation(
            @PathVariable String id,
            Authentication authentication,
            @Valid @RequestBody DonationRequest request) {
        return donationService.updateDonation(
                        id, authentication.getName(), isAdmin(authentication), request)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.<Donation>notFound().build());
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<Donation> cancelDonation(
            @PathVariable String id,
            Authentication authentication) {
        return donationService.cancelDonation(id, authentication.getName())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.<Donation>notFound().build());
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<Donation> updateDonationStatus(
            @PathVariable String id,
            @Valid @RequestBody DonationStatusRequest request) {
        Donation before = donationService.getDonationById(id).orElse(null);
        return volunteerService.updateDonationStatusAsAdmin(id, request)
                .map(donation -> {
                    if ("ASSIGNED".equals(donation.getStatus())) {
                        notificationService.volunteerAssigned(donation);
                    }
                    if ("DISTRIBUTED".equals(donation.getStatus())) {
                        notificationService.donationDistributed(donation);
                    }
                    if (before != null
                            && before.getPickupScheduleStatus()
                            != com.warmconnect.model.PickupScheduleStatus.CANCELLED
                            && donation.getPickupScheduleStatus()
                            == com.warmconnect.model.PickupScheduleStatus.CANCELLED) {
                        notificationService.pickupCancelled(donation);
                    }
                    return ResponseEntity.ok(donation);
                })
                .orElseGet(() -> ResponseEntity.<Donation>notFound().build());
    }

    @PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImageUploadResponse> uploadDonationImage(
            @PathVariable String id,
            Authentication authentication,
            @RequestPart("image") MultipartFile image) {
        ImageUploadResponse response = donationImageService.upload(
                id,
                authentication.getName(),
                isAdmin(authentication),
                image);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> getDonationImage(
            @PathVariable String id,
            Authentication authentication) {
        return ImageHttpResponse.from(donationImageService.getImage(
                id,
                authentication.getName(),
                isAdmin(authentication),
                hasRole(authentication, "ROLE_VOLUNTEER")));
    }

    private static boolean isAdmin(Authentication authentication) {
        return hasRole(authentication, "ROLE_ADMIN");
    }

    private static boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role::equals);
    }
}
