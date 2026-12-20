package com.warmconnect.repository;

import com.warmconnect.exception.BeneficiaryRequestConflictException;
import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.Donation;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
@Profile("local")
public class InMemoryBeneficiaryRequestRepository implements BeneficiaryRequestRepository {

    private final DonationRepository donationRepository;
    private final ConcurrentHashMap<String, BeneficiaryRequest> requests =
            new ConcurrentHashMap<>();

    public InMemoryBeneficiaryRequestRepository(DonationRepository donationRepository) {
        this.donationRepository = donationRepository;
    }

    @Override
    public synchronized BeneficiaryRequest save(BeneficiaryRequest request) {
        BeneficiaryRequest existing = requests.putIfAbsent(
                request.getRequestId(), copy(request));
        if (existing != null) {
            throw new BeneficiaryRequestConflictException(
                    "Beneficiary request already exists");
        }
        return copy(request);
    }

    @Override
    public synchronized Optional<BeneficiaryRequest> findById(String requestId) {
        return Optional.ofNullable(requests.get(requestId)).map(this::copy);
    }

    @Override
    public synchronized Optional<BeneficiaryRequest> attachImage(
            String requestId,
            String expectedBeneficiaryId,
            String imageKey) {
        BeneficiaryRequest request = requests.get(requestId);
        if (request == null
                || !expectedBeneficiaryId.equals(request.getBeneficiaryId())
                || request.getImageKey() != null) {
            return Optional.empty();
        }
        request.setImageKey(imageKey);
        return Optional.of(copy(request));
    }

    @Override
    public synchronized List<BeneficiaryRequest> findByBeneficiaryId(String beneficiaryId) {
        return requests.values().stream()
                .filter(request -> beneficiaryId.equals(request.getBeneficiaryId()))
                .sorted(Comparator.comparing(BeneficiaryRequest::getCreatedAt).reversed())
                .map(this::copy)
                .toList();
    }

    @Override
    public synchronized List<BeneficiaryRequest> findAll(BeneficiaryRequestStatus status) {
        return requests.values().stream()
                .filter(request -> status == null || request.getStatus() == status)
                .sorted(Comparator.comparing(BeneficiaryRequest::getCreatedAt).reversed())
                .map(this::copy)
                .toList();
    }

    @Override
    public synchronized Optional<BeneficiaryRequest> approve(
            String requestId,
            String reviewerId,
            Instant reviewedAt) {
        BeneficiaryRequest request = requests.get(requestId);
        if (request == null || request.getStatus() != BeneficiaryRequestStatus.PENDING) {
            return Optional.empty();
        }
        request.setStatus(BeneficiaryRequestStatus.APPROVED);
        request.setReviewedBy(reviewerId);
        request.setReviewedAt(reviewedAt);
        request.setUpdatedAt(reviewedAt);
        return Optional.of(copy(request));
    }

    @Override
    public synchronized Optional<BeneficiaryRequest> reject(
            String requestId,
            String reviewerId,
            String reason,
            Instant reviewedAt) {
        BeneficiaryRequest request = requests.get(requestId);
        if (request == null || request.getStatus() != BeneficiaryRequestStatus.PENDING) {
            return Optional.empty();
        }
        request.setStatus(BeneficiaryRequestStatus.REJECTED);
        request.setReviewedBy(reviewerId);
        request.setReviewedAt(reviewedAt);
        request.setRejectionReason(reason);
        request.setUpdatedAt(reviewedAt);
        return Optional.of(copy(request));
    }

    @Override
    public synchronized Optional<BeneficiaryRequest> cancel(
            String requestId,
            String beneficiaryId,
            Instant updatedAt) {
        BeneficiaryRequest request = requests.get(requestId);
        if (request == null
                || !beneficiaryId.equals(request.getBeneficiaryId())
                || request.getMatchedDonationId() != null
                || (request.getStatus() != BeneficiaryRequestStatus.PENDING
                && request.getStatus() != BeneficiaryRequestStatus.APPROVED)) {
            return Optional.empty();
        }
        request.setStatus(BeneficiaryRequestStatus.CANCELLED);
        request.setUpdatedAt(updatedAt);
        return Optional.of(copy(request));
    }

    @Override
    public synchronized Optional<BeneficiaryRequest> matchDonation(
            String requestId,
            String donationId,
            String itemType,
            int requestedQuantity,
            Instant updatedAt) {
        BeneficiaryRequest request = requests.get(requestId);
        if (request == null
                || request.getStatus() != BeneficiaryRequestStatus.APPROVED
                || request.getMatchedDonationId() != null
                || !request.getItemType().equals(itemType)
                || request.getQuantity() != requestedQuantity) {
            return Optional.empty();
        }
        Optional<Donation> reserved = donationRepository.reserveForRequest(
                donationId, requestId, itemType, requestedQuantity);
        if (reserved.isEmpty()) {
            return Optional.empty();
        }
        request.setMatchedDonationId(donationId);
        request.setUpdatedAt(updatedAt);
        return Optional.of(copy(request));
    }

    @Override
    public synchronized Optional<BeneficiaryRequest> fulfill(
            String requestId,
            String donationId,
            String fulfilledBy,
            Instant fulfilledAt) {
        BeneficiaryRequest request = requests.get(requestId);
        if (request == null
                || request.getStatus() != BeneficiaryRequestStatus.APPROVED
                || !donationId.equals(request.getMatchedDonationId())) {
            return Optional.empty();
        }
        request.setStatus(BeneficiaryRequestStatus.FULFILLED);
        request.setFulfilledBy(fulfilledBy);
        request.setFulfilledAt(fulfilledAt);
        request.setUpdatedAt(fulfilledAt);
        return Optional.of(copy(request));
    }

    private BeneficiaryRequest copy(BeneficiaryRequest source) {
        BeneficiaryRequest copy = new BeneficiaryRequest();
        copy.setRequestId(source.getRequestId());
        copy.setBeneficiaryId(source.getBeneficiaryId());
        copy.setItemType(source.getItemType());
        copy.setQuantity(source.getQuantity());
        copy.setDeliveryLocation(source.getDeliveryLocation());
        copy.setUrgency(source.getUrgency());
        copy.setStatus(source.getStatus());
        copy.setCreatedAt(source.getCreatedAt());
        copy.setUpdatedAt(source.getUpdatedAt());
        copy.setReviewedBy(source.getReviewedBy());
        copy.setReviewedAt(source.getReviewedAt());
        copy.setRejectionReason(source.getRejectionReason());
        copy.setMatchedDonationId(source.getMatchedDonationId());
        copy.setFulfilledBy(source.getFulfilledBy());
        copy.setFulfilledAt(source.getFulfilledAt());
        copy.setImageKey(source.getImageKey());
        return copy;
    }
}
