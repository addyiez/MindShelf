package com.mindshelf.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Represents the credentials required to authenticate a user.
public record LoginRequestDto(

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 254, message = "Email must not exceed 254 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Size(max = 128, message = "Password must not exceed 128 characters")
        String password
) {

    // Prevents login credentials from appearing in logs.
    @Override
    public String toString() {
        return "LoginRequestDto[REDACTED]";
    }
}