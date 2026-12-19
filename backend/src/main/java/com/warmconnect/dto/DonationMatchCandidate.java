package com.warmconnect.dto;

import com.warmconnect.model.Donation;

public record DonationMatchCandidate(
        String donationId,
        String itemType,
        int quantity,
        String pickupLocation,
        String status) {

    public static DonationMatchCandidate from(Donation donation) {
        return new DonationMatchCandidate(
                donation.getDonationId(),
                donation.getItemType(),
                donation.getQuantity(),
                donation.getPickupLocation(),
                donation.getStatus());
    }
}
