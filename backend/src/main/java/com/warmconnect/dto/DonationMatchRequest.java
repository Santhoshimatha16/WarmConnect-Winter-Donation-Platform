package com.warmconnect.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DonationMatchRequest(
        @NotBlank
        @Size(max = 100)
        String donationId) {
}
