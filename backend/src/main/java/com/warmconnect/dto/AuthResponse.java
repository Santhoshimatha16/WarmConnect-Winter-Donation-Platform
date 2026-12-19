package com.warmconnect.dto;

import com.warmconnect.model.UserRole;

public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String userId,
        String email,
        UserRole role) {
}
