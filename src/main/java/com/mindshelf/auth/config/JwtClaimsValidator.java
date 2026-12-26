package com.mindshelf.auth.config;

import com.mindshelf.auth.UserRole;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

// Validates application-specific claims in MindShelf access tokens.
public class JwtClaimsValidator implements OAuth2TokenValidator<Jwt> {

    private final String audience;

    // Initializes the validator with the expected token audience.
    public JwtClaimsValidator(String audience) {
        this.audience = audience;
    }

    // Validates the audience, user identity, role and required timestamps.
    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {

        if (jwt.getAudience() == null
                || !jwt.getAudience().contains(audience)) {

            return invalidToken();
        }

        if (jwt.getIssuedAt() == null
                || jwt.getExpiresAt() == null
                || !jwt.getExpiresAt().isAfter(jwt.getIssuedAt())) {

            return invalidToken();
        }

        if (jwt.getSubject() == null
                || jwt.getId() == null
                || jwt.getId().isBlank()) {

            return invalidToken();
        }

        try {

            long userId = Long.parseLong(jwt.getSubject());

            if (userId <= 0) {
                return invalidToken();
            }

            String role = jwt.getClaimAsString("role");

            if (role == null) {
                return invalidToken();
            }

            UserRole.valueOf(role);

        } catch (IllegalArgumentException exception) {

            return invalidToken();
        }

        return OAuth2TokenValidatorResult.success();
    }

    // Returns a generic validation failure for an invalid access token.
    private OAuth2TokenValidatorResult invalidToken() {

        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error(
                        "invalid_token",
                        "Invalid access token claims",
                        null
                )
        );
    }
}