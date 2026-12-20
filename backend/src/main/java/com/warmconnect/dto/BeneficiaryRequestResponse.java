package com.warmconnect.dto;

import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.RequestUrgency;

import java.time.Instant;

public record BeneficiaryRequestResponse(
        String requestId,
        String beneficiaryId,
        String itemType,
        int quantity,
        String deliveryLocation,
        RequestUrgency urgency,
        BeneficiaryRequestStatus status,
        Instant createdAt,
        Instant updatedAt,
        String reviewedBy,
        Instant reviewedAt,
        String rejectionReason,
        String matchedDonationId,
        String fulfilledBy,
        Instant fulfilledAt,
        boolean imageAvailable) {

    public static BeneficiaryRequestResponse from(BeneficiaryRequest request) {
        return new BeneficiaryRequestResponse(
                request.getRequestId(),
                request.getBeneficiaryId(),
                request.getItemType(),
                request.getQuantity(),
                request.getDeliveryLocation(),
                request.getUrgency(),
                request.getStatus(),
                request.getCreatedAt(),
                request.getUpdatedAt(),
                request.getReviewedBy(),
                request.getReviewedAt(),
                request.getRejectionReason(),
                request.getMatchedDonationId(),
                request.getFulfilledBy(),
                request.getFulfilledAt(),
                request.isImageAvailable());
    }
}
