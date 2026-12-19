package com.warmconnect.dto;

import com.warmconnect.model.UserRole;

public record UserIdentityResponse(
        String userId,
        String email,
        UserRole role) {
}
