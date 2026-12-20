package com.warmconnect.repository;

import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BeneficiaryRequestRepository {

    BeneficiaryRequest save(BeneficiaryRequest request);

    Optional<BeneficiaryRequest> findById(String requestId);

    Optional<BeneficiaryRequest> attachImage(
            String requestId,
            String expectedBeneficiaryId,
            String imageKey);

    List<BeneficiaryRequest> findByBeneficiaryId(String beneficiaryId);

    List<BeneficiaryRequest> findAll(BeneficiaryRequestStatus status);

    Optional<BeneficiaryRequest> approve(
            String requestId,
            String reviewerId,
            Instant reviewedAt);

    Optional<BeneficiaryRequest> reject(
            String requestId,
            String reviewerId,
            String reason,
            Instant reviewedAt);

    Optional<BeneficiaryRequest> cancel(
            String requestId,
            String beneficiaryId,
            Instant updatedAt);

    Optional<BeneficiaryRequest> matchDonation(
            String requestId,
            String donationId,
            String itemType,
            int requestedQuantity,
            Instant updatedAt);

    Optional<BeneficiaryRequest> fulfill(
            String requestId,
            String donationId,
            String fulfilledBy,
            Instant fulfilledAt);
}
