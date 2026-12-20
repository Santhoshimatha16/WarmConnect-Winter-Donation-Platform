package com.warmconnect.dto;

import com.warmconnect.model.Donation;
import com.warmconnect.model.PickupScheduleStatus;

import java.time.Instant;

public record PickupScheduleResponse(
        String donationId,
        String itemType,
        int quantity,
        String pickupLocation,
        String volunteerId,
        String donationStatus,
        Instant scheduledAt,
        PickupScheduleStatus pickupScheduleStatus) {

    public static PickupScheduleResponse from(Donation donation) {
        return new PickupScheduleResponse(
                donation.getDonationId(),
                donation.getItemType(),
                donation.getQuantity(),
                donation.getPickupLocation(),
                donation.getVolunteerId(),
                donation.getStatus(),
                donation.getPickupScheduledAt(),
                donation.getPickupScheduleStatus());
    }
}
