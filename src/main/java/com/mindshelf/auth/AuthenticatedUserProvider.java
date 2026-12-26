package com.mindshelf.auth;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

// Provides the identity of the currently authenticated user.
@Component
public class AuthenticatedUserProvider {

    // Extracts the authenticated user's ID from the validated JWT.
    public Long getCurrentUserId() {

        Authentication authentication = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Jwt jwt)) {

            throw new AuthenticationCredentialsNotFoundException(
                    "Authentication is required"
            );
        }

        try {

            long userId = Long.parseLong(jwt.getSubject());

            if (userId <= 0) {
                throw new NumberFormatException("Invalid user ID");
            }

            return userId;

        } catch (NumberFormatException exception) {

            throw new AuthenticationCredentialsNotFoundException(
                    "Invalid authenticated user identity"
            );
        }
    }
}