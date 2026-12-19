package com.warmconnect.service;

import com.warmconnect.dto.BeneficiaryRequestCreateRequest;
import com.warmconnect.dto.DonationMatchCandidate;
import com.warmconnect.exception.BeneficiaryRequestConflictException;
import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.Donation;
import com.warmconnect.repository.BeneficiaryRequestRepository;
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
public class BeneficiaryRequestService {

    private final BeneficiaryRequestRepository requestRepository;
    private final DonationRepository donationRepository;

    public BeneficiaryRequestService(
            BeneficiaryRequestRepository requestRepository,
            DonationRepository donationRepository) {
        this.requestRepository = requestRepository;
        this.donationRepository = donationRepository;
    }

    public BeneficiaryRequest create(
            String beneficiaryId,
            BeneficiaryRequestCreateRequest input) {
        Instant now = Instant.now();
        BeneficiaryRequest request = new BeneficiaryRequest();
        request.setRequestId(UUID.randomUUID().toString());
        request.setBeneficiaryId(beneficiaryId);
        request.setItemType(input.itemType().trim().toUpperCase(Locale.ROOT));
        request.setQuantity(input.quantity());
        request.setDeliveryLocation(input.deliveryLocation().trim());
        request.setUrgency(input.urgency());
        request.setStatus(BeneficiaryRequestStatus.PENDING);
        request.setCreatedAt(now);
        request.setUpdatedAt(now);
        return requestRepository.save(request);
    }

    public List<BeneficiaryRequest> getOwnRequests(String beneficiaryId) {
        return requestRepository.findByBeneficiaryId(beneficiaryId);
    }

    public Optional<BeneficiaryRequest> getOwnRequest(
            String requestId,
            String beneficiaryId) {
        return requestRepository.findById(requestId)
                .filter(request -> beneficiaryId.equals(request.getBeneficiaryId()));
    }

    public Optional<BeneficiaryRequest> cancelOwnRequest(
            String requestId,
            String beneficiaryId) {
        Optional<BeneficiaryRequest> existing = getOwnRequest(requestId, beneficiaryId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        BeneficiaryRequest request = existing.orElseThrow();
        if (!request.getStatus().canTransitionTo(BeneficiaryRequestStatus.CANCELLED)
                || request.getMatchedDonationId() != null) {
            throw conflict("Request can no longer be cancelled");
        }
        Optional<BeneficiaryRequest> cancelled = requestRepository.cancel(
                requestId, beneficiaryId, Instant.now());
        if (cancelled.isPresent()) {
            return cancelled;
        }
        return resolveConditionalConflict(requestId);
    }

    public List<BeneficiaryRequest> listRequests(BeneficiaryRequestStatus status) {
        return requestRepository.findAll(status);
    }

    public Optional<BeneficiaryRequest> approve(String requestId, String reviewerId) {
        Optional<BeneficiaryRequest> existing = requestRepository.findById(requestId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        requireTransition(existing.orElseThrow(), BeneficiaryRequestStatus.APPROVED);
        Optional<BeneficiaryRequest> approved = requestRepository.approve(
                requestId, reviewerId, Instant.now());
        return approved.isPresent() ? approved : resolveConditionalConflict(requestId);
    }

    public Optional<BeneficiaryRequest> reject(
            String requestId,
            String reviewerId,
            String reason) {
        Optional<BeneficiaryRequest> existing = requestRepository.findById(requestId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        requireTransition(existing.orElseThrow(), BeneficiaryRequestStatus.REJECTED);
        Optional<BeneficiaryRequest> rejected = requestRepository.reject(
                requestId, reviewerId, reason.trim(), Instant.now());
        return rejected.isPresent() ? rejected : resolveConditionalConflict(requestId);
    }

    public List<DonationMatchCandidate> getMatchingDonations(String requestId) {
        BeneficiaryRequest request = requireRequest(requestId);
        if (request.getStatus() != BeneficiaryRequestStatus.APPROVED
                || request.getMatchedDonationId() != null) {
            throw conflict("Only unmatched approved requests can be matched");
        }
        return donationRepository.findAvailableForRequest(
                        request.getItemType(), request.getQuantity()).stream()
                .filter(donation -> request.getItemType().equals(donation.getItemType()))
                .filter(donation -> donation.getQuantity() >= request.getQuantity())
                .filter(donation -> "AVAILABLE".equals(donation.getStatus()))
                .filter(donation -> donation.getMatchedRequestId() == null)
                .map(DonationMatchCandidate::from)
                .toList();
    }

    public Optional<BeneficiaryRequest> matchDonation(
            String requestId,
            String donationId) {
        BeneficiaryRequest request = requireRequest(requestId);
        if (request.getStatus() != BeneficiaryRequestStatus.APPROVED
                || request.getMatchedDonationId() != null) {
            throw conflict("Only unmatched approved requests can be matched");
        }

        Optional<Donation> candidate = donationRepository.findById(donationId);
        if (candidate.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Donation not found");
        }
        Donation donation = candidate.orElseThrow();
        if (!"AVAILABLE".equals(donation.getStatus())
                || donation.getMatchedRequestId() != null
                || !request.getItemType().equals(donation.getItemType())
                || donation.getQuantity() < request.getQuantity()) {
            throw conflict("Donation is not compatible or is no longer available");
        }

        Optional<BeneficiaryRequest> matched = requestRepository.matchDonation(
                requestId,
                donationId,
                request.getItemType(),
                request.getQuantity(),
                Instant.now());
        if (matched.isPresent()) {
            return matched;
        }
        return resolveConditionalConflict(requestId);
    }

    public Optional<BeneficiaryRequest> fulfill(
            String requestId,
            String fulfilledBy) {
        BeneficiaryRequest request = requireRequest(requestId);
        if (request.getStatus() != BeneficiaryRequestStatus.APPROVED
                || request.getMatchedDonationId() == null) {
            throw conflict("Request must have a matched donation before fulfillment");
        }
        Optional<Donation> donation =
                donationRepository.findById(request.getMatchedDonationId());
        if (donation.isEmpty()) {
            throw conflict("Matched donation no longer exists");
        }
        if (!"DISTRIBUTED".equals(donation.orElseThrow().getStatus())) {
            throw conflict("Request can be fulfilled only after distribution");
        }
        Optional<BeneficiaryRequest> fulfilled = requestRepository.fulfill(
                requestId,
                request.getMatchedDonationId(),
                fulfilledBy,
                Instant.now());
        return fulfilled.isPresent() ? fulfilled : resolveConditionalConflict(requestId);
    }

    private BeneficiaryRequest requireRequest(String requestId) {
        return requestRepository.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Beneficiary request not found"));
    }

    private void requireTransition(
            BeneficiaryRequest request,
            BeneficiaryRequestStatus target) {
        if (!request.getStatus().canTransitionTo(target)) {
            throw conflict("Invalid beneficiary request status transition");
        }
    }

    private Optional<BeneficiaryRequest> resolveConditionalConflict(String requestId) {
        Optional<BeneficiaryRequest> latest = requestRepository.findById(requestId);
        if (latest.isEmpty()) {
            return Optional.empty();
        }
        throw conflict("Beneficiary request changed while the operation was in progress");
    }

    private BeneficiaryRequestConflictException conflict(String message) {
        return new BeneficiaryRequestConflictException(message);
    }
}
