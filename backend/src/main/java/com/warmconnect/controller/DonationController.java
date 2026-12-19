
package com.warmconnect.controller;

import com.warmconnect.dto.DonationRequest;
import com.warmconnect.dto.DonationStatusRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.service.DonationService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/donations")
public class DonationController {

    private final DonationService donationService;

    public DonationController(DonationService donationService) {
        this.donationService = donationService;
    }

    @PostMapping
    public ResponseEntity<Donation> registerDonation(
            @Valid @RequestBody DonationRequest request) {

        Donation donation = donationService.registerDonation(request);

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

    @GetMapping("/{id}")
    public ResponseEntity<Donation> getDonation(@PathVariable String id) {
        return donationService.getDonationById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.<Donation>notFound().build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<Donation> updateDonation(
            @PathVariable String id,
            @Valid @RequestBody DonationRequest request) {
        return donationService.updateDonation(id, request)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.<Donation>notFound().build());
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<Donation> updateDonationStatus(
            @PathVariable String id,
            @Valid @RequestBody DonationStatusRequest request) {
        return donationService.updateDonationStatus(id, request)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.<Donation>notFound().build());
    }
}
