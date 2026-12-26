package com.mindshelf.auth.dto;

import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRole;

import java.time.Instant;

// Represents user information that can safely be returned to the client.
public record UserResponseDto(
        Long id,
        String name,
        String email,
        UserRole role,
        Instant createdAt
) {

    // Converts a user entity into a public-facing response DTO.
    public static UserResponseDto from(User user) {

        return new UserResponseDto(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getCreatedAt()
        );
    }
}