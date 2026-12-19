package com.warmconnect.dto;

import com.warmconnect.model.RequestUrgency;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record BeneficiaryRequestCreateRequest(
        @NotBlank
        @Pattern(regexp = "(?i)^(BLANKET|JACKET|SWEATER)$")
        String itemType,

        @Min(1)
        @Max(1000)
        int quantity,

        @NotBlank
        @Size(max = 300)
        String deliveryLocation,

        @NotNull
        RequestUrgency urgency) {
}
