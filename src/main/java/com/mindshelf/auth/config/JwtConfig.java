package com.mindshelf.auth.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

// Configures JWT signing and validation for access tokens.
@Configuration
public class JwtConfig {

    // Creates the signing key from the configured Base64 secret.
    @Bean
    public SecretKey jwtSecretKey(
            @Value("${mindshelf.jwt.secret}") String secret) {

        byte[] decodedKey = Base64.getDecoder().decode(secret);

        if (decodedKey.length < 32) {

            throw new IllegalArgumentException(
                    "JWT secret must contain at least 32 bytes"
            );
        }

        return new SecretKeySpec(decodedKey, "HmacSHA256");
    }

    // Provides an encoder for generating signed JWT access tokens.
    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {

        return new NimbusJwtEncoder(
                new ImmutableSecret<>(jwtSecretKey)
        );
    }

    // Provides a decoder that validates signatures and required claims.
    @Bean
    public JwtDecoder jwtDecoder(
            SecretKey jwtSecretKey,
            @Value("${mindshelf.jwt.issuer}") String issuer,
            @Value("${mindshelf.jwt.audience}") String audience) {

        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(issuer),
                        new JwtClaimsValidator(audience)
                )
        );

        return decoder;
    }
}