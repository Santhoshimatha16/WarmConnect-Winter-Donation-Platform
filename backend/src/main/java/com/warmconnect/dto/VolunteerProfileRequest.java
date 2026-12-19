package com.warmconnect.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record VolunteerProfileRequest(
        boolean available,

        @NotEmpty
        @Size(max = 50)
        List<@NotBlank @Size(max = 100) String> serviceAreas,

        @Min(1)
        @Max(50)
        int maxActiveAssignments) {
}
