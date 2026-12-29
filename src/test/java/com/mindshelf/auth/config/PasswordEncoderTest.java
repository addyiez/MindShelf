package com.mindshelf.auth.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

// Verifies secure password hashing and verification using Argon2id.
class PasswordEncoderTest {

    private static final String PASSWORD = "MindShelf@123";

    private PasswordEncoder passwordEncoder;

    // Initializes the password encoder using the production configuration.
    @BeforeEach
    void setUp() {

        PasswordEncoderConfig config =
                new PasswordEncoderConfig();

        passwordEncoder = config.passwordEncoder();
    }

    // Verifies that the configured encoder uses Argon2.
    @Test
    void shouldUseArgon2PasswordEncoder() {

        assertInstanceOf(
                Argon2PasswordEncoder.class,
                passwordEncoder
        );
    }

    // Verifies that password encoding produces a nonempty hash.
    @Test
    void shouldEncodePasswordSuccessfully() {

        String encodedPassword =
                passwordEncoder.encode(PASSWORD);

        assertNotNull(encodedPassword);
        assertFalse(encodedPassword.isBlank());
    }

    // Verifies that the encoded password differs from the raw password.
    @Test
    void shouldNotStoreRawPassword() {

        String encodedPassword =
                passwordEncoder.encode(PASSWORD);

        assertNotEquals(PASSWORD, encodedPassword);
        assertFalse(encodedPassword.contains(PASSWORD));
    }

    // Verifies that the correct password matches its generated hash.
    @Test
    void shouldMatchCorrectPassword() {

        String encodedPassword =
                passwordEncoder.encode(PASSWORD);

        assertTrue(
                passwordEncoder.matches(
                        PASSWORD,
                        encodedPassword
                )
        );
    }

    // Verifies that an incorrect password does not match the hash.
    @Test
    void shouldRejectIncorrectPassword() {

        String encodedPassword =
                passwordEncoder.encode(PASSWORD);

        assertFalse(
                passwordEncoder.matches(
                        "IncorrectPassword@123",
                        encodedPassword
                )
        );
    }

    // Verifies that random salts produce different hashes for the same password.
    @Test
    void shouldGenerateDifferentHashesForSamePassword() {

        String firstHash =
                passwordEncoder.encode(PASSWORD);

        String secondHash =
                passwordEncoder.encode(PASSWORD);

        assertNotEquals(firstHash, secondHash);
    }

    // Verifies that independently salted hashes match the same password.
    @Test
    void shouldMatchBothHashesForSamePassword() {

        String firstHash =
                passwordEncoder.encode(PASSWORD);

        String secondHash =
                passwordEncoder.encode(PASSWORD);

        assertTrue(
                passwordEncoder.matches(PASSWORD, firstHash)
        );

        assertTrue(
                passwordEncoder.matches(PASSWORD, secondHash)
        );
    }

    // Verifies that password verification is case-sensitive.
    @Test
    void shouldRejectPasswordWithDifferentCase() {

        String encodedPassword =
                passwordEncoder.encode(PASSWORD);

        assertFalse(
                passwordEncoder.matches(
                        "mindshelf@123",
                        encodedPassword
                )
        );
    }

    // Verifies that the generated hash uses the Argon2id algorithm.
    @Test
    void shouldGenerateArgon2idHash() {

        String encodedPassword =
                passwordEncoder.encode(PASSWORD);

        assertTrue(
                encodedPassword.startsWith("$argon2id$")
        );
    }

    // Verifies that the generated hash contains the configured security parameters.
    @Test
    void shouldUseConfiguredArgon2Parameters() {

        String encodedPassword =
                passwordEncoder.encode(PASSWORD);

        assertTrue(
                encodedPassword.contains(
                        "$m=19456,t=2,p=1$"
                )
        );
    }

    // Verifies that password whitespace is preserved during verification.
    @Test
    void shouldPreservePasswordWhitespace() {

        String passwordWithWhitespace =
                " " + PASSWORD + " ";

        String encodedPassword =
                passwordEncoder.encode(passwordWithWhitespace);

        assertTrue(
                passwordEncoder.matches(
                        passwordWithWhitespace,
                        encodedPassword
                )
        );

        assertFalse(
                passwordEncoder.matches(
                        PASSWORD,
                        encodedPassword
                )
        );
    }

    // Verifies that Unicode passwords can be hashed and verified.
    @Test
    void shouldSupportUnicodePasswords() {

        String unicodePassword =
                "MindShelf@\u0928\u092E\u0938\u094D\u0924\u0947";

        String encodedPassword =
                passwordEncoder.encode(unicodePassword);

        assertTrue(
                passwordEncoder.matches(
                        unicodePassword,
                        encodedPassword
                )
        );
    }
}