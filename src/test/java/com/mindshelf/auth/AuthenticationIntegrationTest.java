package com.mindshelf.auth;

import com.mindshelf.auth.dto.LoginRequestDto;
import com.mindshelf.auth.dto.RefreshTokenRequestDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.auth.token.RefreshTokenRepository;
import com.mindshelf.support.MockAiServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Verifies authentication endpoints using real security services and PostgreSQL.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@MockAiServices
class AuthenticationIntegrationTest {

    private static final String BASE_URL = "/api/v1/auth";

    private static final String REGISTER_URL = BASE_URL + "/register";

    private static final String LOGIN_URL = BASE_URL + "/login";

    private static final String REFRESH_URL = BASE_URL + "/refresh";

    private static final String LOGOUT_URL = BASE_URL + "/logout";

    private static final String ME_URL = BASE_URL + "/me";

    private static final String USER_NAME = "MindShelf Integration User";

    private static final String PASSWORD = "MindShelf@123";

    private static final String INVALID_PASSWORD = "Incorrect@123";

    private static final String TEST_DATABASE = "mindshelf_test";

    private static final String TEST_ISSUER = "mindshelf-test";

    private static final String TEST_AUDIENCE = "mindshelf-api-test";

    private static final long ACCESS_TOKEN_EXPIRATION = 900L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String email;

    // Verifies the test database and generates a unique account email.
    @BeforeEach
    void setUp() {

        assertTestDatabase();

        email = "auth-integration-"
                + UUID.randomUUID()
                + "@example.com";
    }

    // Removes only the account and sessions created by the current test.
    @AfterEach
    void tearDown() {

        assertTestDatabase();

        if (email == null) {
            return;
        }

        jdbcTemplate.update("""
                DELETE FROM refresh_tokens
                WHERE user_id IN (
                    SELECT id FROM users WHERE email = ?
                )
                """, email);

        jdbcTemplate.update("""
                DELETE FROM users
                WHERE email = ?
                """, email);
    }

    // Verifies that registration persists a real user account.
    @Test
    void shouldRegisterAndPersistUser() throws Exception {

        JsonNode response = registerUser();

        User user = findRegisteredUser();

        assertNotNull(user.getId());
        assertEquals(USER_NAME, user.getName());
        assertEquals(email, user.getEmail());
        assertEquals(UserRole.USER, user.getRole());

        assertNotNull(user.getCreatedAt());
        assertNotNull(user.getUpdatedAt());

        assertEquals(
                user.getId().longValue(),
                response.path("user").path("id").asLong()
        );

        assertEquals(
                email,
                response.path("user").path("email").asText()
        );

        assertEquals(
                "USER",
                response.path("user").path("role").asText()
        );
    }

    // Verifies that registration stores an Argon2id hash instead of a raw password.
    @Test
    void shouldStoreEncodedPassword() throws Exception {

        registerUser();

        User user = findRegisteredUser();

        assertNotEquals(
                PASSWORD,
                user.getPasswordHash()
        );

        assertTrue(
                user.getPasswordHash().startsWith("$argon2id$")
        );

        assertTrue(
                passwordEncoder.matches(
                        PASSWORD,
                        user.getPasswordHash()
                )
        );

        assertFalse(
                passwordEncoder.matches(
                        INVALID_PASSWORD,
                        user.getPasswordHash()
                )
        );
    }

    // Verifies that registration persists a normalized email address.
    @Test
    void shouldNormalizeRegisteredEmail() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                email.toUpperCase(Locale.ROOT),
                PASSWORD
        );

        performPost(REGISTER_URL, request)
                .andExpect(status().isCreated());

        User user = findRegisteredUser();

        assertEquals(email, user.getEmail());

        assertTrue(
                userRepository.findByEmail(
                        email.toUpperCase(Locale.ROOT)
                ).isEmpty()
        );
    }

    // Verifies that registration removes surrounding whitespace from the name.
    @Test
    void shouldNormalizeRegisteredName() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                "  " + USER_NAME + "  ",
                email,
                PASSWORD
        );

        performPost(REGISTER_URL, request)
                .andExpect(status().isCreated());

        assertEquals(
                USER_NAME,
                findRegisteredUser().getName()
        );
    }

    // Verifies that registration returns a valid signed JWT.
    @Test
    void shouldGenerateValidAccessToken() throws Exception {

        JsonNode response = registerUser();

        String accessToken = response
                .path("accessToken")
                .asText();

        Jwt jwt = jwtDecoder.decode(accessToken);

        User user = findRegisteredUser();

        assertEquals(
                user.getId().toString(),
                jwt.getSubject()
        );

        assertEquals(
                TEST_ISSUER,
                jwt.getClaimAsString("iss")
        );

        assertTrue(
                jwt.getAudience().contains(TEST_AUDIENCE)
        );

        assertEquals(
                "USER",
                jwt.getClaimAsString("role")
        );

        assertNotNull(jwt.getId());
        assertFalse(jwt.getId().isBlank());

        assertNotNull(jwt.getIssuedAt());
        assertNotNull(jwt.getExpiresAt());

        assertTrue(
                jwt.getExpiresAt().isAfter(Instant.now())
        );

        assertEquals(
                ACCESS_TOKEN_EXPIRATION,
                jwt.getExpiresAt().getEpochSecond()
                        - jwt.getIssuedAt().getEpochSecond()
        );

        assertEquals(
                "HS256",
                jwt.getHeaders().get("alg")
        );
    }

    // Verifies that refresh tokens are persisted using SHA-256 hashes.
    @Test
    void shouldPersistHashedRefreshToken() throws Exception {

        JsonNode response = registerUser();

        String refreshToken = response
                .path("refreshToken")
                .asText();

        String tokenHash = calculateHash(refreshToken);

        User user = findRegisteredUser();

        assertTrue(
                refreshToken.matches("[A-Za-z0-9_-]{43}")
        );

        assertEquals(64, tokenHash.length());

        assertEquals(
                user.getId(),
                refreshTokenRepository
                        .findUserIdByTokenHash(tokenHash)
                        .orElseThrow()
        );

        assertTrue(
                refreshTokenRepository
                        .findUserIdByTokenHash(refreshToken)
                        .isEmpty()
        );
    }

    // Verifies that duplicate registration does not create another account.
    @Test
    void shouldRejectDuplicateRegistration() throws Exception {

        registerUser();

        Long originalUserId = findRegisteredUser().getId();

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                email,
                PASSWORD
        );

        performPost(REGISTER_URL, request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.path").value(REGISTER_URL));

        assertEquals(
                originalUserId,
                findRegisteredUser().getId()
        );

        assertEquals(1L, countRegisteredUsers());
        assertEquals(1L, countUserSessions());
    }

    // Verifies that duplicate email detection is case insensitive.
    @Test
    void shouldRejectDuplicateEmailWithDifferentCase()
            throws Exception {

        registerUser();

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                email.toUpperCase(Locale.ROOT),
                PASSWORD
        );

        performPost(REGISTER_URL, request)
                .andExpect(status().isConflict());

        assertEquals(1L, countRegisteredUsers());
        assertEquals(1L, countUserSessions());
    }

    // Verifies that invalid registration does not persist an account.
    @Test
    void shouldRejectInvalidRegistrationWithoutPersistence()
            throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                email,
                "weakpassword"
        );

        performPost(REGISTER_URL, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.password").exists());

        assertTrue(
                userRepository.findByEmail(email).isEmpty()
        );

        assertEquals(0L, countRegisteredUsers());
        assertEquals(0L, countUserSessions());
    }

    // Verifies that a registered user can authenticate with the correct password.
    @Test
    void shouldLoginRegisteredUser() throws Exception {

        registerUser();

        JsonNode response = loginUser(email, PASSWORD);

        User user = findRegisteredUser();

        assertEquals(
                user.getId().longValue(),
                response.path("user").path("id").asLong()
        );

        Jwt jwt = jwtDecoder.decode(
                response.path("accessToken").asText()
        );

        assertEquals(
                user.getId().toString(),
                jwt.getSubject()
        );

        assertEquals(1L, countRegisteredUsers());
        assertEquals(2L, countUserSessions());
    }

    // Verifies that login normalizes email addresses before authentication.
    @Test
    void shouldLoginUsingUppercaseEmail() throws Exception {

        registerUser();

        JsonNode response = loginUser(
                email.toUpperCase(Locale.ROOT),
                PASSWORD
        );

        assertEquals(
                email,
                response.path("user").path("email").asText()
        );

        assertEquals(2L, countUserSessions());
    }

    // Verifies that an incorrect password cannot create a session.
    @Test
    void shouldRejectIncorrectPassword() throws Exception {

        registerUser();

        LoginRequestDto request = new LoginRequestDto(
                email,
                INVALID_PASSWORD
        );

        performPost(LOGIN_URL, request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());

        assertEquals(1L, countUserSessions());
    }

    // Verifies that an unknown account cannot authenticate.
    @Test
    void shouldRejectUnknownUser() throws Exception {

        LoginRequestDto request = new LoginRequestDto(
                email,
                PASSWORD
        );

        performPost(LOGIN_URL, request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());

        assertEquals(0L, countRegisteredUsers());
        assertEquals(0L, countUserSessions());
    }

    // Verifies that unknown accounts and incorrect passwords return the same error.
    @Test
    void shouldReturnConsistentInvalidCredentialsError()
            throws Exception {

        JsonNode unknownUserError = readResponse(
                performPost(
                        LOGIN_URL,
                        new LoginRequestDto(email, PASSWORD)
                ).andExpect(status().isUnauthorized())
        );

        registerUser();

        JsonNode incorrectPasswordError = readResponse(
                performPost(
                        LOGIN_URL,
                        new LoginRequestDto(email, INVALID_PASSWORD)
                ).andExpect(status().isUnauthorized())
        );

        assertEquals(
                unknownUserError.path("message").asText(),
                incorrectPasswordError.path("message").asText()
        );

        assertEquals(1L, countUserSessions());
    }

    // Verifies that repeated logins generate independent authentication sessions.
    @Test
    void shouldCreateIndependentLoginSessions() throws Exception {

        JsonNode registration = registerUser();

        JsonNode firstLogin = loginUser(email, PASSWORD);

        JsonNode secondLogin = loginUser(email, PASSWORD);

        assertNotEquals(
                registration.path("refreshToken").asText(),
                firstLogin.path("refreshToken").asText()
        );

        assertNotEquals(
                firstLogin.path("refreshToken").asText(),
                secondLogin.path("refreshToken").asText()
        );

        assertNotEquals(
                firstLogin.path("accessToken").asText(),
                secondLogin.path("accessToken").asText()
        );

        assertEquals(3L, countUserSessions());
    }

    // Verifies that a real access token authenticates the current user request.
    @Test
    void shouldRetrieveCurrentUserUsingRealAccessToken()
            throws Exception {

        JsonNode response = registerUser();

        User user = findRegisteredUser();

        mockMvc.perform(get(ME_URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + response.path("accessToken").asText()
                        ))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ))
                .andExpect(jsonPath("$.id").value(user.getId().intValue()))
                .andExpect(jsonPath("$.name").value(USER_NAME))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    // Verifies that protected endpoints reject requests without authentication.
    @Test
    void shouldRejectUnauthenticatedRequest() throws Exception {

        mockMvc.perform(get(ME_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer"
                ))
                .andExpect(jsonPath("$.status").value(401));
    }

    // Verifies that modifying a signed access token invalidates its signature.
    @Test
    void shouldRejectTamperedAccessToken() throws Exception {

        JsonNode response = registerUser();

        String accessToken = response
                .path("accessToken")
                .asText();

        String tamperedToken = tamperTokenSignature(accessToken);

        mockMvc.perform(get(ME_URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + tamperedToken
                        ))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer"
                ))
                .andExpect(jsonPath("$.status").value(401));
    }

    // Verifies that a refresh token cannot be used as an access token.
    @Test
    void shouldRejectRefreshTokenAsBearerToken() throws Exception {

        JsonNode response = registerUser();

        mockMvc.perform(get(ME_URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + response.path("refreshToken").asText()
                        ))
                .andExpect(status().isUnauthorized());
    }

    // Verifies that normal users cannot access administrator routes.
    @Test
    void shouldRejectUserAccessToAdminRoutes() throws Exception {

        JsonNode response = registerUser();

        mockMvc.perform(get("/api/v1/admin/test")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + response.path("accessToken").asText()
                        ))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value(
                        "You do not have permission to access this resource"
                ));
    }

    // Verifies that refresh returns a new usable access token.
    @Test
    void shouldRefreshAndAuthenticateWithNewAccessToken()
            throws Exception {

        JsonNode registration = registerUser();

        RefreshTokenRequestDto request =
                new RefreshTokenRequestDto(
                        registration.path("refreshToken").asText()
                );

        JsonNode refreshed = readResponse(
                performPost(REFRESH_URL, request)
                        .andExpect(status().isOk())
        );

        assertNotEquals(
                registration.path("accessToken").asText(),
                refreshed.path("accessToken").asText()
        );

        assertNotEquals(
                registration.path("refreshToken").asText(),
                refreshed.path("refreshToken").asText()
        );

        mockMvc.perform(get(ME_URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + refreshed.path("accessToken").asText()
                        ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        assertEquals(2L, countUserSessions());
    }

    // Verifies that logout prevents subsequent refresh token usage.
    @Test
    void shouldLogoutAndRejectRevokedRefreshToken()
            throws Exception {

        JsonNode registration = registerUser();

        RefreshTokenRequestDto request =
                new RefreshTokenRequestDto(
                        registration.path("refreshToken").asText()
                );

        performPost(LOGOUT_URL, request)
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        performPost(REFRESH_URL, request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    // Verifies that successful registration does not expose password fields.
    @Test
    void shouldNotExposePasswordInAuthenticationResponse()
            throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                email,
                PASSWORD
        );

        performPost(REGISTER_URL, request)
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ))
                .andExpect(jsonPath("$.accessToken").exists())
                .andExpect(jsonPath("$.refreshToken").exists())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    // Registers the current test account and returns its authentication response.
    private JsonNode registerUser() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                email,
                PASSWORD
        );

        return readResponse(
                performPost(REGISTER_URL, request)
                        .andExpect(status().isCreated())
        );
    }

    // Authenticates an account and returns its authentication response.
    private JsonNode loginUser(
            String loginEmail,
            String password) throws Exception {

        LoginRequestDto request = new LoginRequestDto(
                loginEmail,
                password
        );

        return readResponse(
                performPost(LOGIN_URL, request)
                        .andExpect(status().isOk())
        );
    }

    // Sends a JSON request to the specified authentication endpoint.
    private ResultActions performPost(
            String url,
            Object request) throws Exception {

        return mockMvc.perform(post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    // Converts the HTTP response body into a JSON tree.
    private JsonNode readResponse(
            ResultActions result) throws Exception {

        return objectMapper.readTree(
                result.andReturn()
                        .getResponse()
                        .getContentAsString()
        );
    }

    // Retrieves the account persisted for the current test.
    private User findRegisteredUser() {

        return userRepository.findByEmail(email)
                .orElseThrow();
    }

    // Counts accounts matching the current test email.
    private long countRegisteredUsers() {

        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM users
                WHERE email = ?
                """, Long.class, email);

        return count == null ? 0L : count;
    }

    // Counts all refresh token records belonging to the current test account.
    private long countUserSessions() {

        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM refresh_tokens token
                JOIN users account
                    ON token.user_id = account.id
                WHERE account.email = ?
                """, Long.class, email);

        return count == null ? 0L : count;
    }

    // Calculates the SHA-256 hash of a raw refresh token.
    private String calculateHash(String token) throws Exception {

        byte[] hash = MessageDigest
                .getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8));

        return HexFormat.of().formatHex(hash);
    }

    // Modifies the first signature character to invalidate a signed JWT.
    private String tamperTokenSignature(String token) {

        String[] parts = token.split("\\.");

        assertEquals(3, parts.length);
        assertFalse(parts[2].isEmpty());

        char replacement =
                parts[2].charAt(0) == 'A' ? 'B' : 'A';

        return parts[0]
                + "."
                + parts[1]
                + "."
                + replacement
                + parts[2].substring(1);
    }

    // Prevents test data cleanup against a non-test database.
    private void assertTestDatabase() {

        String database = jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
        );

        assertEquals(
                TEST_DATABASE,
                database,
                "Authentication tests must use mindshelf_test"
        );
    }
}