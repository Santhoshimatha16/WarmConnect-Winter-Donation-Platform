package com.warmconnect.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VolunteerAssignmentRequest(
        @NotBlank
        @Size(max = 100)
        String volunteerId) {
}
