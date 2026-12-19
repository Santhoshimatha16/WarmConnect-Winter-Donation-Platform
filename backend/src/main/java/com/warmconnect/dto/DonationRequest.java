
package com.warmconnect.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record DonationRequest(

    @NotBlank(message = "Donor name is required")
    String donorName,

    @NotBlank(message = "Item type is required")
    @Pattern(
        regexp = "(?i)^(BLANKET|JACKET|SWEATER)$",
        message = "Item type must be BLANKET, JACKET or SWEATER"
    )
    String itemType,

    @Min(value = 1, message = "Quantity must be at least 1")
    @Max(value = 1000, message = "Quantity cannot exceed 1000")
    int quantity,

    @NotBlank(message = "Pickup location is required")
    String pickupLocation

) {
}
