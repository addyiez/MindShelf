package com.mindshelf.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Represents the information required to register a new user.
public record RegisterRequestDto(

        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name must not exceed 100 characters")
        String name,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 254, message = "Email must not exceed 254 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Size(
                min = 8,
                max = 128,
                message = "Password must contain between 15 and 128 characters"
        )
        String password
) {

    // Prevents registration credentials from appearing in logs.
    @Override
    public String toString() {
        return "RegisterRequestDto[REDACTED]";
    }
}