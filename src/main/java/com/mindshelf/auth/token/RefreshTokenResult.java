package com.mindshelf.auth.token;

import com.mindshelf.auth.User;

import java.time.Instant;

// Holds a newly issued refresh token and its associated user.
public record RefreshTokenResult(
        String token,
        User user,
        Instant expiresAt
) {

    // Prevents sensitive token and user details from appearing in logs.
    @Override
    public String toString() {
        return "RefreshTokenResult[REDACTED]";
    }
}