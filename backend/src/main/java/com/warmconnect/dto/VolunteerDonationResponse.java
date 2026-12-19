package com.warmconnect.dto;

import com.warmconnect.model.Donation;

import java.time.Instant;

public record VolunteerDonationResponse(
        String donationId,
        String itemType,
        int quantity,
        String pickupLocation,
        String status,
        Instant createdAt) {

    public static VolunteerDonationResponse from(Donation donation) {
        return new VolunteerDonationResponse(
                donation.getDonationId(),
                donation.getItemType(),
                donation.getQuantity(),
                donation.getPickupLocation(),
                donation.getStatus(),
                donation.getCreatedAt());
    }
}
