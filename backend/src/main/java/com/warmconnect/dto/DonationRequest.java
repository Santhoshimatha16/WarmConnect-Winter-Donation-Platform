
package com.warmconnect.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DonationRequest(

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
    @Size(max = 500, message = "Pickup location cannot exceed 500 characters")
    String pickupLocation

) {
}
