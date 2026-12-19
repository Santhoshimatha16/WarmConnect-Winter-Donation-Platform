package com.warmconnect.dto;

import com.warmconnect.model.DonationStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

public record DonationStatusRequest(
        @NotNull DonationStatus status,
        String volunteerId) {

    @AssertTrue(message = "volunteerId is required only when assigning a donation")
    public boolean isVolunteerIdValidForStatus() {
        return DonationStatus.isVolunteerIdValidFor(status, volunteerId);
    }
}
