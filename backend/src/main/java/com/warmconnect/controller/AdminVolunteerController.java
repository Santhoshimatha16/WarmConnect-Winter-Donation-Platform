package com.warmconnect.controller;

import com.warmconnect.dto.VolunteerAssignmentRequest;
import com.warmconnect.dto.VolunteerDonationResponse;
import com.warmconnect.dto.VolunteerProfileRequest;
import com.warmconnect.dto.VolunteerProfileResponse;
import com.warmconnect.dto.VolunteerProvisionRequest;
import com.warmconnect.service.VolunteerManagementService;
import com.warmconnect.service.NotificationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminVolunteerController {

    private final VolunteerManagementService volunteerService;
    private final NotificationService notificationService;

    public AdminVolunteerController(
            VolunteerManagementService volunteerService,
            NotificationService notificationService) {
        this.volunteerService = volunteerService;
        this.notificationService = notificationService;
    }

    @PostMapping("/volunteers")
    public ResponseEntity<VolunteerProfileResponse> provisionVolunteer(
            @Valid @RequestBody VolunteerProvisionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(volunteerService.provisionVolunteer(request));
    }

    @GetMapping("/volunteers")
    public ResponseEntity<List<VolunteerProfileResponse>> listVolunteers() {
        return ResponseEntity.ok(volunteerService.listVolunteers());
    }

    @GetMapping("/volunteers/eligible")
    public ResponseEntity<List<VolunteerProfileResponse>> listEligibleVolunteers(
            @RequestParam String pickupLocation) {
        return ResponseEntity.ok(
                volunteerService.listEligibleVolunteers(pickupLocation));
    }

    @PutMapping("/volunteers/{volunteerId}/profile")
    public ResponseEntity<VolunteerProfileResponse> updateVolunteerProfile(
            @PathVariable String volunteerId,
            @Valid @RequestBody VolunteerProfileRequest request) {
        return volunteerService.updateVolunteerProfile(volunteerId, request)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/donations/{donationId}/assignment")
    public ResponseEntity<VolunteerDonationResponse> assignDonation(
            @PathVariable String donationId,
            @Valid @RequestBody VolunteerAssignmentRequest request) {
        return volunteerService.assignDonation(donationId, request.volunteerId())
                .map(donation -> {
                    notificationService.volunteerAssigned(donation);
                    return VolunteerDonationResponse.from(donation);
                })
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
