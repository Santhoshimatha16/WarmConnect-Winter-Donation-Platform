package com.warmconnect.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BeneficiaryRequestRejection(
        @NotBlank
        @Size(max = 500)
        String reason) {
}
