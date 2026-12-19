package com.warmconnect.controller;

import com.warmconnect.dto.VolunteerDonationResponse;
import com.warmconnect.dto.VolunteerProfileRequest;
import com.warmconnect.dto.VolunteerProfileResponse;
import com.warmconnect.service.VolunteerManagementService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/volunteers/me")
public class VolunteerController {

    private final VolunteerManagementService volunteerService;

    public VolunteerController(VolunteerManagementService volunteerService) {
        this.volunteerService = volunteerService;
    }

    @PostMapping("/profile")
    public ResponseEntity<VolunteerProfileResponse> createProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody VolunteerProfileRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(volunteerService.createOwnProfile(jwt.getSubject(), request));
    }

    @GetMapping("/profile")
    public ResponseEntity<VolunteerProfileResponse> getProfile(
            @AuthenticationPrincipal Jwt jwt) {
        return volunteerService.getOwnProfile(jwt.getSubject())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/profile")
    public ResponseEntity<VolunteerProfileResponse> updateProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody VolunteerProfileRequest request) {
        return volunteerService.updateOwnProfile(jwt.getSubject(), request)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/donations")
    public ResponseEntity<List<VolunteerDonationResponse>> getAssignedDonations(
            @AuthenticationPrincipal Jwt jwt) {
        List<VolunteerDonationResponse> response =
                volunteerService.getOwnAssignedDonations(jwt.getSubject()).stream()
                        .map(VolunteerDonationResponse::from)
                        .toList();
        return ResponseEntity.ok(response);
    }

    @PostMapping("/donations/{donationId}/pickup")
    public ResponseEntity<VolunteerDonationResponse> markPickedUp(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String donationId) {
        return volunteerService.markOwnDonationPickedUp(jwt.getSubject(), donationId)
                .map(VolunteerDonationResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
