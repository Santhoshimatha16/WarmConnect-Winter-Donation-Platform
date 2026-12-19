
package com.warmconnect.service;

import com.warmconnect.dto.DonationRequest;
import com.warmconnect.dto.DonationStatusRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.repository.DonationRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class DonationService {

    private final DonationRepository donationRepository;

    public DonationService(DonationRepository donationRepository) {
        this.donationRepository = donationRepository;
    }

    public Donation registerDonation(DonationRequest request) {

        Donation donation = new Donation();

        donation.setDonationId(UUID.randomUUID().toString());
        donation.setDonorName(request.donorName().trim());
        donation.setItemType(request.itemType().toUpperCase());
        donation.setQuantity(request.quantity());
        donation.setPickupLocation(request.pickupLocation().trim());

        donation.setVolunteerId(null);
        donation.setStatus("AVAILABLE");
        donation.setCreatedAt(Instant.now());

        return donationRepository.save(donation);
    }

    public List<Donation> getAllDonations() {
        return donationRepository.findAll();
    }

    public Optional<Donation> getDonationById(String donationId) {
        return donationRepository.findById(donationId);
    }

    public Optional<Donation> updateDonation(
            String donationId,
            DonationRequest request) {
        Optional<Donation> updated = donationRepository.updateDetails(
                donationId,
                request.donorName().trim(),
                request.itemType().toUpperCase(Locale.ROOT),
                request.quantity(),
                request.pickupLocation().trim());
        if (updated.isPresent() || donationRepository.findById(donationId).isEmpty()) {
            return updated;
        }
        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Matched donation details cannot be changed");
    }

    public Optional<Donation> updateDonationStatus(
            String donationId,
            DonationStatusRequest request) {
        validateStatusRequest(request);

        Optional<Donation> existingDonation =
                donationRepository.findById(donationId);
        if (existingDonation.isEmpty()) {
            return Optional.empty();
        }

        Donation donation = existingDonation.orElseThrow();
        DonationStatus currentStatus = parseStatus(donation.getStatus());
        DonationStatus requestedStatus = request.status();
        if (!currentStatus.canTransitionTo(requestedStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid donation status transition");
        }

        String volunteerId = requestedStatus == DonationStatus.ASSIGNED
                ? request.volunteerId().trim()
                : null;
        boolean clearVolunteerId = currentStatus == DonationStatus.ASSIGNED
                && requestedStatus == DonationStatus.AVAILABLE;

        Optional<Donation> updatedDonation = donationRepository.updateStatus(
                donationId,
                currentStatus,
                requestedStatus,
                volunteerId,
                clearVolunteerId);
        if (updatedDonation.isPresent()) {
            return updatedDonation;
        }

        if (donationRepository.findById(donationId).isEmpty()) {
            return Optional.empty();
        }
        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Donation status changed while the update was in progress");
    }

    private void validateStatusRequest(DonationStatusRequest request) {
        if (request == null || request.status() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Donation status is required");
        }
        if (!DonationStatus.isVolunteerIdValidFor(
                request.status(), request.volunteerId())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A nonblank volunteerId is required only when assigning a donation");
        }
    }

    private DonationStatus parseStatus(String status) {
        if (status == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Donation has no valid current status");
        }
        try {
            return DonationStatus.valueOf(status);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Donation has an unsupported current status",
                    exception);
        }
    }
}
