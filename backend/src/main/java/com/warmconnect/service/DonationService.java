
package com.warmconnect.service;

import com.warmconnect.dto.DonationRequest;
import com.warmconnect.dto.DonationStatusRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.UserRepository;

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
    private final UserRepository userRepository;

    public DonationService(
            DonationRepository donationRepository,
            UserRepository userRepository) {
        this.donationRepository = donationRepository;
        this.userRepository = userRepository;
    }

    public Donation registerDonation(String donorId, DonationRequest request) {
        User donor = userRepository.findById(donorId)
                .filter(user -> user.isEnabled() && user.getRole() == UserRole.DONOR)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN, "Enabled donor account is required"));

        Donation donation = new Donation();

        donation.setDonationId(UUID.randomUUID().toString());
        donation.setDonorId(donor.getUserId());
        donation.setDonorName(donor.getFullName());
        donation.setItemType(request.itemType().toUpperCase(Locale.ROOT));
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

    public List<Donation> getDonationsForDonor(String donorId) {
        return donationRepository.findByDonorId(donorId);
    }

    public Optional<Donation> getDonationById(String donationId) {
        return donationRepository.findById(donationId);
    }

    public Optional<Donation> getDonationByIdForUser(
            String donationId,
            String userId,
            boolean admin) {
        return donationRepository.findById(donationId)
                .filter(donation -> admin || userId.equals(donation.getDonorId()));
    }

    public Optional<Donation> updateDonation(
            String donationId,
            String userId,
            boolean admin,
            DonationRequest request) {
        Optional<Donation> existing = donationRepository.findById(donationId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Donation donation = existing.orElseThrow();
        if (!admin && !userId.equals(donation.getDonorId())) {
            return Optional.empty();
        }
        if (!DonationStatus.AVAILABLE.name().equals(donation.getStatus())
                || donation.getMatchedRequestId() != null) {
            throw conflict("Only unmatched available donations can be edited");
        }

        Optional<Donation> updated = donationRepository.updateDetails(
                donationId,
                admin ? null : userId,
                request.itemType().toUpperCase(Locale.ROOT),
                request.quantity(),
                request.pickupLocation().trim());
        if (updated.isPresent() || donationRepository.findById(donationId).isEmpty()) {
            return updated;
        }
        throw conflict("Donation changed while the update was in progress");
    }

    public Optional<Donation> cancelDonation(String donationId, String donorId) {
        Optional<Donation> existing = donationRepository.findById(donationId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Donation donation = existing.orElseThrow();
        if (!donorId.equals(donation.getDonorId())) {
            return Optional.empty();
        }
        if (!DonationStatus.AVAILABLE.name().equals(donation.getStatus())
                || donation.getMatchedRequestId() != null) {
            throw conflict("Only unmatched available donations can be cancelled");
        }

        Optional<Donation> cancelled =
                donationRepository.cancelAvailableDonation(donationId, donorId);
        if (cancelled.isPresent() || donationRepository.findById(donationId).isEmpty()) {
            return cancelled;
        }
        throw conflict("Donation changed while cancellation was in progress");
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

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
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
