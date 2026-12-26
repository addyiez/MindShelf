package com.mindshelf.auth.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

// Configures secure password hashing for user authentication.
@Configuration
public class PasswordEncoderConfig {

    // Provides an Argon2id encoder for hashing and verifying passwords.
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(
                16,
                32,
                1,
                19456,
                2
        );
    }
}