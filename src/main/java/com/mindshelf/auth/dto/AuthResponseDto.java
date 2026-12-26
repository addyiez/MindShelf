package com.mindshelf.auth.dto;

import java.time.Instant;

// Represents the authentication tokens and authenticated user details.
public record AuthResponseDto(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        Instant refreshTokenExpiresAt,
        UserResponseDto user
) {

    // Prevents authentication tokens from appearing in logs.
    @Override
    public String toString() {
        return "AuthResponseDto[REDACTED]";
    }
}