package com.mindshelf.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// Represents a refresh token submitted for rotation or revocation.
public record RefreshTokenRequestDto(

        @NotBlank(message = "Refresh token is required")
        @Pattern(
                regexp = "[A-Za-z0-9_-]{43}",
                message = "Invalid refresh token format"
        )
        String refreshToken
) {

    // Prevents the raw refresh token from appearing in logs.
    @Override
    public String toString() {
        return "RefreshTokenRequestDto[REDACTED]";
    }
}