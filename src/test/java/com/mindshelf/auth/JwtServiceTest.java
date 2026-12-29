package com.mindshelf.auth;

import com.mindshelf.auth.config.JwtConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies JWT generation, signing and access token claims.
class JwtServiceTest {

    private static final Long USER_ID = 1L;

    private static final Long OTHER_USER_ID = 2L;

    private static final String ISSUER = "mindshelf-test";

    private static final String AUDIENCE = "mindshelf-api-test";

    private static final long ACCESS_TOKEN_EXPIRATION = 900L;

    private static final String TEST_SECRET =
            "test-only-jwt-secret-for-mindshelf-tests";

    private static final String OTHER_TEST_SECRET =
            "another-test-only-jwt-secret-for-mindshelf";

    private JwtService jwtService;

    private JwtDecoder jwtDecoder;

    private JwtConfig jwtConfig;

    private User user;

    // Initializes real JWT components using a test-only signing secret.
    @BeforeEach
    void setUp() {

        jwtConfig = new JwtConfig();

        SecretKey secretKey = createSecretKey(TEST_SECRET);

        JwtEncoder jwtEncoder =
                jwtConfig.jwtEncoder(secretKey);

        jwtDecoder = jwtConfig.jwtDecoder(
                secretKey,
                ISSUER,
                AUDIENCE
        );

        jwtService = new JwtService(jwtEncoder);

        ReflectionTestUtils.setField(
                jwtService,
                "issuer",
                ISSUER
        );

        ReflectionTestUtils.setField(
                jwtService,
                "audience",
                AUDIENCE
        );

        ReflectionTestUtils.setField(
                jwtService,
                "accessTokenExpiration",
                ACCESS_TOKEN_EXPIRATION
        );

        user = createUser(USER_ID, UserRole.USER);
    }

    // Verifies that a signed access token is generated successfully.
    @Test
    void shouldGenerateAccessToken() {

        String accessToken =
                jwtService.generateAccessToken(user);

        assertNotNull(accessToken);
        assertFalse(accessToken.isBlank());
        assertEquals(3, accessToken.split("\\.").length);
    }

    // Verifies that the generated token can be decoded and validated.
    @Test
    void shouldDecodeGeneratedAccessToken() {

        String accessToken =
                jwtService.generateAccessToken(user);

        Jwt decodedToken = assertDoesNotThrow(
                () -> jwtDecoder.decode(accessToken)
        );

        assertNotNull(decodedToken);
        assertEquals(
                accessToken,
                decodedToken.getTokenValue()
        );
    }

    // Verifies that access tokens are signed using HS256.
    @Test
    void shouldUseHs256SigningAlgorithm() {

        Jwt jwt = generateAndDecodeToken(user);

        assertEquals(
                "HS256",
                jwt.getHeaders().get("alg")
        );
    }

    // Verifies that the subject contains the authenticated user's ID.
    @Test
    void shouldIncludeUserIdAsSubject() {

        Jwt jwt = generateAndDecodeToken(user);

        assertEquals(
                USER_ID.toString(),
                jwt.getSubject()
        );
    }

    // Verifies that the token contains the configured issuer.
    @Test
    void shouldIncludeConfiguredIssuer() {

        Jwt jwt = generateAndDecodeToken(user);

        assertEquals(
                ISSUER,
                jwt.getClaimAsString("iss")
        );
    }

    // Verifies that the token contains the configured audience.
    @Test
    void shouldIncludeConfiguredAudience() {

        Jwt jwt = generateAndDecodeToken(user);

        assertEquals(
                List.of(AUDIENCE),
                jwt.getAudience()
        );
    }

    // Verifies that a regular user's role is included in the token.
    @Test
    void shouldIncludeUserRole() {

        Jwt jwt = generateAndDecodeToken(user);

        assertEquals(
                UserRole.USER.name(),
                jwt.getClaimAsString("role")
        );
    }

    // Verifies that an administrator's role is included in the token.
    @Test
    void shouldIncludeAdminRole() {

        User admin = createUser(
                OTHER_USER_ID,
                UserRole.ADMIN
        );

        Jwt jwt = generateAndDecodeToken(admin);

        assertEquals(
                UserRole.ADMIN.name(),
                jwt.getClaimAsString("role")
        );
    }

    // Verifies that the token contains a valid issued-at timestamp.
    @Test
    void shouldIncludeIssuedAtTimestamp() {

        Instant beforeGeneration =
                Instant.now().minusSeconds(1);

        Jwt jwt = generateAndDecodeToken(user);

        Instant afterGeneration = Instant.now();

        assertNotNull(jwt.getIssuedAt());

        assertFalse(
                jwt.getIssuedAt().isBefore(beforeGeneration)
        );

        assertFalse(
                jwt.getIssuedAt().isAfter(afterGeneration)
        );
    }

    // Verifies that the token expiration occurs after its creation.
    @Test
    void shouldIncludeValidExpirationTimestamp() {

        Jwt jwt = generateAndDecodeToken(user);

        assertNotNull(jwt.getIssuedAt());
        assertNotNull(jwt.getExpiresAt());

        assertTrue(
                jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
        );
    }

    // Verifies that the token lifetime matches the configured duration.
    @Test
    void shouldUseConfiguredAccessTokenLifetime() {

        Jwt jwt = generateAndDecodeToken(user);

        long tokenLifetime = Duration.between(
                jwt.getIssuedAt(),
                jwt.getExpiresAt()
        ).getSeconds();

        assertEquals(
                ACCESS_TOKEN_EXPIRATION,
                tokenLifetime
        );
    }

    // Verifies that the configured token lifetime is returned correctly.
    @Test
    void shouldReturnConfiguredAccessTokenExpiration() {

        assertEquals(
                ACCESS_TOKEN_EXPIRATION,
                jwtService.getAccessTokenExpiration()
        );
    }

    // Verifies that each access token contains a valid UUID identifier.
    @Test
    void shouldIncludeValidJwtId() {

        Jwt jwt = generateAndDecodeToken(user);

        assertNotNull(jwt.getId());
        assertFalse(jwt.getId().isBlank());

        assertDoesNotThrow(
                () -> UUID.fromString(jwt.getId())
        );
    }

    // Verifies that tokens generated for the same user have unique IDs.
    @Test
    void shouldGenerateUniqueJwtIds() {

        Jwt firstToken = generateAndDecodeToken(user);

        Jwt secondToken = generateAndDecodeToken(user);

        assertNotEquals(
                firstToken.getId(),
                secondToken.getId()
        );

        assertNotEquals(
                firstToken.getTokenValue(),
                secondToken.getTokenValue()
        );
    }

    // Verifies that different users receive tokens with their own identities.
    @Test
    void shouldGenerateTokensForDifferentUsers() {

        User otherUser = createUser(
                OTHER_USER_ID,
                UserRole.USER
        );

        Jwt firstToken = generateAndDecodeToken(user);

        Jwt secondToken = generateAndDecodeToken(otherUser);

        assertEquals(
                USER_ID.toString(),
                firstToken.getSubject()
        );

        assertEquals(
                OTHER_USER_ID.toString(),
                secondToken.getSubject()
        );

        assertNotEquals(
                firstToken.getSubject(),
                secondToken.getSubject()
        );
    }

    // Verifies that a different signing key cannot validate the token.
    @Test
    void shouldRejectTokenWithDifferentSigningKey() {

        String accessToken =
                jwtService.generateAccessToken(user);

        SecretKey otherSecretKey =
                createSecretKey(OTHER_TEST_SECRET);

        JwtDecoder otherDecoder = jwtConfig.jwtDecoder(
                otherSecretKey,
                ISSUER,
                AUDIENCE
        );

        assertThrows(
                JwtException.class,
                () -> otherDecoder.decode(accessToken)
        );
    }

    // Verifies that modifying the token signature causes validation to fail.
    @Test
    void shouldRejectTokenWithTamperedSignature() {

        String accessToken =
                jwtService.generateAccessToken(user);

        String[] tokenParts = accessToken.split("\\.");

        String signature = tokenParts[2];

        char replacement =
                signature.charAt(0) == 'A' ? 'B' : 'A';

        String modifiedSignature =
                replacement + signature.substring(1);

        String tamperedToken =
                tokenParts[0] + "."
                        + tokenParts[1] + "."
                        + modifiedSignature;

        assertThrows(
                JwtException.class,
                () -> jwtDecoder.decode(tamperedToken)
        );
    }

    // Verifies that tokens issued by an unexpected issuer are rejected.
    @Test
    void shouldRejectTokenWithUnexpectedIssuer() {

        ReflectionTestUtils.setField(
                jwtService,
                "issuer",
                "unexpected-issuer"
        );

        String accessToken =
                jwtService.generateAccessToken(user);

        assertThrows(
                JwtException.class,
                () -> jwtDecoder.decode(accessToken)
        );
    }

    // Verifies that tokens intended for another audience are rejected.
    @Test
    void shouldRejectTokenWithUnexpectedAudience() {

        ReflectionTestUtils.setField(
                jwtService,
                "audience",
                "another-application"
        );

        String accessToken =
                jwtService.generateAccessToken(user);

        assertThrows(
                JwtException.class,
                () -> jwtDecoder.decode(accessToken)
        );
    }

    // Verifies that a correctly formed but expired access token is rejected.
    @Test
    void shouldRejectExpiredAccessToken() {

        Instant issuedAt = Instant.now().minusSeconds(1200);

        Instant expiresAt =
                issuedAt.plusSeconds(ACCESS_TOKEN_EXPIRATION);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject(USER_ID.toString())
                .id(UUID.randomUUID().toString())
                .claim("role", UserRole.USER.name())
                .build();

        JwsHeader header = JwsHeader
                .with(MacAlgorithm.HS256)
                .build();

        JwtEncoder jwtEncoder = jwtConfig.jwtEncoder(
                createSecretKey(TEST_SECRET)
        );

        String accessToken = jwtEncoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();

        assertThrows(
                JwtException.class,
                () -> jwtDecoder.decode(accessToken)
        );
    }

    // Verifies that access tokens do not expose private account details.
    @Test
    void shouldNotIncludeSensitiveUserInformation() {

        Jwt jwt = generateAndDecodeToken(user);

        assertFalse(
                jwt.getClaims().containsKey("password")
        );

        assertFalse(
                jwt.getClaims().containsKey("passwordHash")
        );

        assertFalse(
                jwt.getClaims().containsKey("email")
        );

        assertFalse(
                jwt.getClaims().containsKey("name")
        );

        verify(user, never()).getPasswordHash();
        verify(user, never()).getEmail();
        verify(user, never()).getName();
    }

    // Creates a mocked user with the specified identity and role.
    private User createUser(Long userId, UserRole role) {

        User mockedUser = mock(User.class);

        when(mockedUser.getId()).thenReturn(userId);

        when(mockedUser.getRole()).thenReturn(role);

        return mockedUser;
    }

    // Generates and validates an access token for the supplied user.
    private Jwt generateAndDecodeToken(User user) {

        String accessToken =
                jwtService.generateAccessToken(user);

        return jwtDecoder.decode(accessToken);
    }

    // Creates a signing key through the production JWT configuration.
    private SecretKey createSecretKey(String secret) {

        String encodedSecret = Base64.getEncoder()
                .encodeToString(
                        secret.getBytes(StandardCharsets.UTF_8)
                );

        return jwtConfig.jwtSecretKey(encodedSecret);
    }
}