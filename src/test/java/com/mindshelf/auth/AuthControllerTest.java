package com.mindshelf.auth;

import com.mindshelf.auth.config.SecurityConfig;
import com.mindshelf.auth.config.SecurityErrorHandler;
import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.LoginRequestDto;
import com.mindshelf.auth.dto.RefreshTokenRequestDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.auth.dto.UserResponseDto;
import com.mindshelf.auth.exception.EmailAlreadyExistsException;
import com.mindshelf.auth.exception.InvalidCredentialsException;
import com.mindshelf.auth.exception.UserNotFoundException;
import com.mindshelf.auth.token.RefreshTokenException;
import com.mindshelf.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Verifies authentication endpoints, validation and HTTP security behaviour.
@WebMvcTest(AuthController.class)
@ActiveProfiles("test")
@Import({
        SecurityConfig.class,
        SecurityErrorHandler.class,
        GlobalExceptionHandler.class
})
class AuthControllerTest {

    private static final String BASE_URL = "/api/v1/auth";

    private static final String REGISTER_URL = BASE_URL + "/register";

    private static final String LOGIN_URL = BASE_URL + "/login";

    private static final String REFRESH_URL = BASE_URL + "/refresh";

    private static final String LOGOUT_URL = BASE_URL + "/logout";

    private static final String ME_URL = BASE_URL + "/me";

    private static final Long USER_ID = 1L;

    private static final Long OTHER_USER_ID = 2L;

    private static final String USER_NAME = "MindShelf User";

    private static final String EMAIL = "user@example.com";

    private static final String PASSWORD = "MindShelf@123";

    private static final String ACCESS_TOKEN = "test-access-token";

    private static final String REFRESH_TOKEN = "a".repeat(43);

    private static final String NEW_ACCESS_TOKEN = "new-access-token";

    private static final String NEW_REFRESH_TOKEN = "b".repeat(43);

    private static final long ACCESS_TOKEN_EXPIRATION = 900L;

    private static final Instant CREATED_AT =
            Instant.parse("2026-01-01T10:00:00Z");

    private static final Instant REFRESH_TOKEN_EXPIRES_AT =
            Instant.parse("2026-01-08T10:00:00Z");

    private static final String VALIDATION_ERROR_MESSAGE =
            "Request validation failed";

    private static final String AUTHENTICATION_ERROR_MESSAGE =
            "Authentication is required or the access token is invalid";

    private static final String INVALID_REFRESH_TOKEN_MESSAGE =
            "Invalid or expired refresh token";

    private static final String PASSWORD_LENGTH_MESSAGE =
            "Password must contain between 8 and 128 characters";

    private static final String PASSWORD_COMPLEXITY_MESSAGE =
            "Password must contain an uppercase letter, a lowercase letter, "
                    + "a number and a special character (@#$%!&*)";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private RegisterRequestDto registerRequest;

    private LoginRequestDto loginRequest;

    private RefreshTokenRequestDto refreshTokenRequest;

    private UserResponseDto userResponse;

    private AuthResponseDto authResponse;

    private AuthResponseDto refreshedAuthResponse;

    // Initializes reusable authentication request and response fixtures.
    @BeforeEach
    void setUp() {

        registerRequest = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                PASSWORD
        );

        loginRequest = new LoginRequestDto(
                EMAIL,
                PASSWORD
        );

        refreshTokenRequest =
                new RefreshTokenRequestDto(REFRESH_TOKEN);

        userResponse = new UserResponseDto(
                USER_ID,
                USER_NAME,
                EMAIL,
                UserRole.USER,
                CREATED_AT
        );

        authResponse = new AuthResponseDto(
                ACCESS_TOKEN,
                REFRESH_TOKEN,
                "Bearer",
                ACCESS_TOKEN_EXPIRATION,
                REFRESH_TOKEN_EXPIRES_AT,
                userResponse
        );

        refreshedAuthResponse = new AuthResponseDto(
                NEW_ACCESS_TOKEN,
                NEW_REFRESH_TOKEN,
                "Bearer",
                ACCESS_TOKEN_EXPIRATION,
                REFRESH_TOKEN_EXPIRES_AT,
                userResponse
        );
    }

    // Verifies that registration succeeds without an access token.
    @Test
    void shouldRegisterNewUser() throws Exception {

        when(authService.register(registerRequest))
                .thenReturn(authResponse);

        ResultActions result = performPost(
                REGISTER_URL,
                registerRequest
        ).andExpect(status().isCreated());

        assertAuthResponse(
                result,
                ACCESS_TOKEN,
                REFRESH_TOKEN
        );

        verify(authService).register(registerRequest);
    }

    // Verifies that registration rejects an already registered email.
    @Test
    void shouldRejectDuplicateEmail() throws Exception {

        EmailAlreadyExistsException exception =
                new EmailAlreadyExistsException();

        when(authService.register(registerRequest))
                .thenThrow(exception);

        ResultActions result = performPost(
                REGISTER_URL,
                registerRequest
        ).andExpect(status().isConflict());

        assertErrorResponse(
                result,
                409,
                exception.getMessage(),
                REGISTER_URL
        );

        verify(authService).register(registerRequest);
    }

    // Verifies that registration rejects a missing name.
    @Test
    void shouldRejectRegistrationWithoutName() throws Exception {

        Map<String, String> request = Map.of(
                "email", EMAIL,
                "password", PASSWORD
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "name",
                "Name is required"
        );
    }

    // Verifies that registration rejects a blank name.
    @Test
    void shouldRejectRegistrationWithBlankName() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                "   ",
                EMAIL,
                PASSWORD
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "name",
                "Name is required"
        );
    }

    // Verifies that registration rejects names exceeding the size limit.
    @Test
    void shouldRejectRegistrationWithLongName() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                "a".repeat(101),
                EMAIL,
                PASSWORD
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "name",
                "Name must not exceed 100 characters"
        );
    }

    // Verifies that registration accepts the maximum supported name length.
    @Test
    void shouldAcceptMaximumNameLength() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                "a".repeat(100),
                EMAIL,
                PASSWORD
        );

        when(authService.register(request))
                .thenReturn(authResponse);

        performPost(REGISTER_URL, request)
                .andExpect(status().isCreated());

        verify(authService).register(request);
    }

    // Verifies that registration rejects a missing email.
    @Test
    void shouldRejectRegistrationWithoutEmail() throws Exception {

        Map<String, String> request = Map.of(
                "name", USER_NAME,
                "password", PASSWORD
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "email",
                "Email is required"
        );
    }

    // Verifies that registration rejects invalid email formats.
    @ParameterizedTest
    @ValueSource(strings = {
            "invalid-email",
            "user@",
            "@example.com",
            "user example@example.com"
    })
    void shouldRejectInvalidRegistrationEmail(
            String email) throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                email,
                PASSWORD
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "email",
                "Email must be valid"
        );
    }

    // Verifies that registration rejects email addresses exceeding the limit.
    @Test
    void shouldRejectRegistrationWithLongEmail() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                "a".repeat(64) + "@"
                        + "b".repeat(63) + "."
                        + "c".repeat(63) + "."
                        + "d".repeat(63) + ".com",
                PASSWORD
        );

        performPost(REGISTER_URL, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists());

        verifyNoInteractions(authService);
    }

    // Verifies that registration rejects a missing password.
    @Test
    void shouldRejectRegistrationWithoutPassword() throws Exception {

        Map<String, String> request = Map.of(
                "name", USER_NAME,
                "email", EMAIL
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "password",
                "Password is required"
        );
    }

    // Verifies that registration rejects a blank password.
    @Test
    void shouldRejectRegistrationWithBlankPassword() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                " ".repeat(8)
        );

        performPost(REGISTER_URL, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.password").exists());

        verifyNoInteractions(authService);
    }

    // Verifies that passwords shorter than eight characters are rejected.
    @Test
    void shouldRejectShortRegistrationPassword() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                "Abc@123"
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "password",
                PASSWORD_LENGTH_MESSAGE
        );
    }

    // Verifies that passwords exceeding 128 characters are rejected.
    @Test
    void shouldRejectLongRegistrationPassword() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                "Aa1@" + "x".repeat(125)
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "password",
                PASSWORD_LENGTH_MESSAGE
        );
    }

    // Verifies that an eight-character complex password is accepted.
    @Test
    void shouldAcceptMinimumPasswordLength() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                "Abcd@123"
        );

        when(authService.register(request))
                .thenReturn(authResponse);

        performPost(REGISTER_URL, request)
                .andExpect(status().isCreated());

        verify(authService).register(request);
    }

    // Verifies that a 128-character complex password is accepted.
    @Test
    void shouldAcceptMaximumPasswordLength() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                "Aa1@" + "x".repeat(124)
        );

        when(authService.register(request))
                .thenReturn(authResponse);

        performPost(REGISTER_URL, request)
                .andExpect(status().isCreated());

        verify(authService).register(request);
    }

    // Verifies that passwords missing required character categories are rejected.
    @ParameterizedTest
    @ValueSource(strings = {
            "mindshelf@123",
            "MINDSHELF@123",
            "MindShelf@abc",
            "MindShelf123",
            "MindShelf?123",
            "123456789",
            "abcdefgh"
    })
    void shouldRejectPasswordWithoutRequiredComplexity(
            String password) throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                password
        );

        assertValidationFailure(
                REGISTER_URL,
                request,
                "password",
                PASSWORD_COMPLEXITY_MESSAGE
        );
    }

    // Verifies that every configured special character satisfies the password policy.
    @ParameterizedTest
    @ValueSource(strings = {
            "@",
            "#",
            "$",
            "%",
            "!",
            "&",
            "*"
    })
    void shouldAcceptConfiguredSpecialCharacters(
            String specialCharacter) throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                "MindShelf123" + specialCharacter
        );

        when(authService.register(request))
                .thenReturn(authResponse);

        performPost(REGISTER_URL, request)
                .andExpect(status().isCreated());

        verify(authService).register(request);
    }

    // Verifies that additional characters are permitted in complex passwords.
    @Test
    void shouldAcceptAdditionalPasswordCharacters() throws Exception {

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                "MindShelf@123?_-"
        );

        when(authService.register(request))
                .thenReturn(authResponse);

        performPost(REGISTER_URL, request)
                .andExpect(status().isCreated());

        verify(authService).register(request);
    }

    // Verifies that malformed registration JSON is rejected.
    @Test
    void shouldRejectMalformedRegistrationJson() throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    // Verifies that registration requires a request body.
    @Test
    void shouldRejectRegistrationWithoutRequestBody() throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    // Verifies that valid credentials return an authentication response.
    @Test
    void shouldLoginSuccessfully() throws Exception {

        when(authService.login(loginRequest))
                .thenReturn(authResponse);

        ResultActions result = performPost(
                LOGIN_URL,
                loginRequest
        ).andExpect(status().isOk());

        assertAuthResponse(
                result,
                ACCESS_TOKEN,
                REFRESH_TOKEN
        );

        verify(authService).login(loginRequest);
    }

    // Verifies that incorrect credentials return an unauthorized response.
    @Test
    void shouldRejectInvalidLoginCredentials() throws Exception {

        InvalidCredentialsException exception =
                new InvalidCredentialsException();

        when(authService.login(loginRequest))
                .thenThrow(exception);

        ResultActions result = performPost(
                LOGIN_URL,
                loginRequest
        ).andExpect(status().isUnauthorized());

        assertErrorResponse(
                result,
                401,
                exception.getMessage(),
                LOGIN_URL
        );

        verify(authService).login(loginRequest);
    }

    // Verifies that login rejects a missing email.
    @Test
    void shouldRejectLoginWithoutEmail() throws Exception {

        Map<String, String> request = Map.of(
                "password", PASSWORD
        );

        assertValidationFailure(
                LOGIN_URL,
                request,
                "email",
                "Email is required"
        );
    }

    // Verifies that login rejects malformed email addresses.
    @Test
    void shouldRejectLoginWithInvalidEmail() throws Exception {

        LoginRequestDto request = new LoginRequestDto(
                "invalid-email",
                PASSWORD
        );

        assertValidationFailure(
                LOGIN_URL,
                request,
                "email",
                "Email must be valid"
        );
    }

    // Verifies that login rejects email addresses exceeding the limit.
    @Test
    void shouldRejectLoginWithLongEmail() throws Exception {

        LoginRequestDto request = new LoginRequestDto(
                "a".repeat(255) + "@example.com",
                PASSWORD
        );

        performPost(LOGIN_URL, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists());

        verifyNoInteractions(authService);
    }

    // Verifies that login rejects a missing password.
    @Test
    void shouldRejectLoginWithoutPassword() throws Exception {

        Map<String, String> request = Map.of(
                "email", EMAIL
        );

        assertValidationFailure(
                LOGIN_URL,
                request,
                "password",
                "Password is required"
        );
    }

    // Verifies that login rejects a blank password.
    @Test
    void shouldRejectLoginWithBlankPassword() throws Exception {

        LoginRequestDto request = new LoginRequestDto(
                EMAIL,
                "   "
        );

        assertValidationFailure(
                LOGIN_URL,
                request,
                "password",
                "Password is required"
        );
    }

    // Verifies that login rejects passwords exceeding 128 characters.
    @Test
    void shouldRejectLoginWithLongPassword() throws Exception {

        LoginRequestDto request = new LoginRequestDto(
                EMAIL,
                "a".repeat(129)
        );

        assertValidationFailure(
                LOGIN_URL,
                request,
                "password",
                "Password must not exceed 128 characters"
        );
    }

    // Verifies that login does not enforce the registration complexity policy.
    @Test
    void shouldAllowLegacyPasswordDuringLogin() throws Exception {

        LoginRequestDto request = new LoginRequestDto(
                EMAIL,
                "legacy-password"
        );

        when(authService.login(request))
                .thenReturn(authResponse);

        performPost(LOGIN_URL, request)
                .andExpect(status().isOk());

        verify(authService).login(request);
    }

    // Verifies that login delegates short existing passwords for verification.
    @Test
    void shouldAllowShortLegacyPasswordDuringLogin() throws Exception {

        LoginRequestDto request = new LoginRequestDto(
                EMAIL,
                "old123"
        );

        when(authService.login(request))
                .thenReturn(authResponse);

        performPost(LOGIN_URL, request)
                .andExpect(status().isOk());

        verify(authService).login(request);
    }

    // Verifies that malformed login JSON is rejected.
    @Test
    void shouldRejectMalformedLoginJson() throws Exception {

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    // Verifies that refresh returns newly issued authentication tokens.
    @Test
    void shouldRefreshAuthenticationTokens() throws Exception {

        when(authService.refresh(refreshTokenRequest))
                .thenReturn(refreshedAuthResponse);

        ResultActions result = performPost(
                REFRESH_URL,
                refreshTokenRequest
        ).andExpect(status().isOk());

        assertAuthResponse(
                result,
                NEW_ACCESS_TOKEN,
                NEW_REFRESH_TOKEN
        );

        verify(authService).refresh(refreshTokenRequest);
    }

    // Verifies that invalid refresh tokens return an unauthorized response.
    @Test
    void shouldRejectInvalidRefreshToken() throws Exception {

        when(authService.refresh(refreshTokenRequest))
                .thenThrow(new RefreshTokenException(
                        INVALID_REFRESH_TOKEN_MESSAGE
                ));

        ResultActions result = performPost(
                REFRESH_URL,
                refreshTokenRequest
        ).andExpect(status().isUnauthorized());

        assertErrorResponse(
                result,
                401,
                INVALID_REFRESH_TOKEN_MESSAGE,
                REFRESH_URL
        );

        verify(authService).refresh(refreshTokenRequest);
    }

    // Verifies that refresh rejects a missing token.
    @Test
    void shouldRejectRefreshWithoutToken() throws Exception {

        assertValidationFailure(
                REFRESH_URL,
                Map.of(),
                "refreshToken",
                "Refresh token is required"
        );
    }

    // Verifies that refresh rejects a blank token.
    @Test
    void shouldRejectBlankRefreshToken() throws Exception {

        performPost(
                REFRESH_URL,
                new RefreshTokenRequestDto("   ")
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.refreshToken").exists());

        verifyNoInteractions(authService);
    }

    // Verifies that refresh rejects tokens with an invalid format.
    @ParameterizedTest
    @ValueSource(strings = {
            "invalid-token",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa=",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa+",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/"
    })
    void shouldRejectMalformedRefreshToken(
            String token) throws Exception {

        assertValidationFailure(
                REFRESH_URL,
                new RefreshTokenRequestDto(token),
                "refreshToken",
                "Invalid refresh token format"
        );
    }

    // Verifies that URL-safe refresh token characters are accepted.
    @Test
    void shouldAcceptUrlSafeRefreshToken() throws Exception {

        RefreshTokenRequestDto request =
                new RefreshTokenRequestDto(
                        "a".repeat(41) + "_-"
                );

        when(authService.refresh(request))
                .thenReturn(refreshedAuthResponse);

        performPost(REFRESH_URL, request)
                .andExpect(status().isOk());

        verify(authService).refresh(request);
    }

    // Verifies that refresh requires a request body.
    @Test
    void shouldRejectRefreshWithoutRequestBody() throws Exception {

        mockMvc.perform(post(REFRESH_URL)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    // Verifies that logout returns an empty response without requiring JWT authentication.
    @Test
    void shouldLogoutSuccessfully() throws Exception {

        performPost(LOGOUT_URL, refreshTokenRequest)
                .andExpect(status().isNoContent())
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ))
                .andExpect(content().string(""));

        verify(authService).logout(refreshTokenRequest);
    }

    // Verifies that repeated logout requests can be delegated successfully.
    @Test
    void shouldAllowRepeatedLogout() throws Exception {

        performPost(LOGOUT_URL, refreshTokenRequest)
                .andExpect(status().isNoContent());

        performPost(LOGOUT_URL, refreshTokenRequest)
                .andExpect(status().isNoContent());

        verify(authService, times(2))
                .logout(refreshTokenRequest);
    }

    // Verifies that logout rejects a missing refresh token.
    @Test
    void shouldRejectLogoutWithoutToken() throws Exception {

        assertValidationFailure(
                LOGOUT_URL,
                Map.of(),
                "refreshToken",
                "Refresh token is required"
        );
    }

    // Verifies that logout rejects a blank refresh token.
    @Test
    void shouldRejectLogoutWithBlankToken() throws Exception {

        performPost(
                LOGOUT_URL,
                new RefreshTokenRequestDto("   ")
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.refreshToken").exists());

        verifyNoInteractions(authService);
    }

    // Verifies that logout rejects malformed refresh tokens.
    @ParameterizedTest
    @ValueSource(strings = {
            "invalid-token",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa="
    })
    void shouldRejectLogoutWithMalformedToken(
            String token) throws Exception {

        assertValidationFailure(
                LOGOUT_URL,
                new RefreshTokenRequestDto(token),
                "refreshToken",
                "Invalid refresh token format"
        );
    }

    // Verifies that logout maps refresh token service failures to HTTP 401.
    @Test
    void shouldHandleLogoutTokenFailure() throws Exception {

        doThrow(new RefreshTokenException(
                INVALID_REFRESH_TOKEN_MESSAGE
        )).when(authService).logout(refreshTokenRequest);

        ResultActions result = performPost(
                LOGOUT_URL,
                refreshTokenRequest
        ).andExpect(status().isUnauthorized());

        assertErrorResponse(
                result,
                401,
                INVALID_REFRESH_TOKEN_MESSAGE,
                LOGOUT_URL
        );
    }

    // Verifies that logout requires a request body.
    @Test
    void shouldRejectLogoutWithoutRequestBody() throws Exception {

        mockMvc.perform(post(LOGOUT_URL)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authService);
    }

    // Verifies that authenticated users can retrieve their account details.
    @Test
    void shouldReturnCurrentUserDetails() throws Exception {

        when(authService.getCurrentUser(USER_ID))
                .thenReturn(userResponse);

        mockMvc.perform(get(ME_URL)
                        .with(jwt()
                                .jwt(token -> token
                                        .subject(USER_ID.toString())
                                        .claim("role", "USER"))
                                .authorities(
                                        new SimpleGrantedAuthority("ROLE_USER")
                                )))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ))
                .andExpect(content().contentTypeCompatibleWith(
                        MediaType.APPLICATION_JSON
                ))
                .andExpect(jsonPath("$.id").value(USER_ID.intValue()))
                .andExpect(jsonPath("$.name").value(USER_NAME))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        verify(authService).getCurrentUser(USER_ID);
    }

    // Verifies that account retrieval uses the authenticated JWT subject.
    @Test
    void shouldUseAuthenticatedUserIdentity() throws Exception {

        UserResponseDto otherUser = new UserResponseDto(
                OTHER_USER_ID,
                "Other User",
                "other@example.com",
                UserRole.USER,
                CREATED_AT
        );

        when(authService.getCurrentUser(OTHER_USER_ID))
                .thenReturn(otherUser);

        mockMvc.perform(get(ME_URL)
                        .with(jwt()
                                .jwt(token -> token
                                        .subject(OTHER_USER_ID.toString())
                                        .claim("role", "USER"))
                                .authorities(
                                        new SimpleGrantedAuthority("ROLE_USER")
                                )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id")
                        .value(OTHER_USER_ID.intValue()))
                .andExpect(jsonPath("$.email")
                        .value("other@example.com"));

        verify(authService).getCurrentUser(OTHER_USER_ID);

        verify(authService, never())
                .getCurrentUser(USER_ID);
    }

    // Verifies that a supplied user ID cannot override the authenticated identity.
    @Test
    void shouldIgnoreClientSuppliedUserId() throws Exception {

        when(authService.getCurrentUser(USER_ID))
                .thenReturn(userResponse);

        mockMvc.perform(get(ME_URL)
                        .param("userId", OTHER_USER_ID.toString())
                        .with(jwt()
                                .jwt(token -> token
                                        .subject(USER_ID.toString())
                                        .claim("role", "USER"))
                                .authorities(
                                        new SimpleGrantedAuthority("ROLE_USER")
                                )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id")
                        .value(USER_ID.intValue()));

        verify(authService).getCurrentUser(USER_ID);

        verify(authService, never())
                .getCurrentUser(OTHER_USER_ID);
    }

    // Verifies that administrators can retrieve their own account details.
    @Test
    void shouldReturnAuthenticatedAdminDetails() throws Exception {

        UserResponseDto adminResponse = new UserResponseDto(
                USER_ID,
                USER_NAME,
                EMAIL,
                UserRole.ADMIN,
                CREATED_AT
        );

        when(authService.getCurrentUser(USER_ID))
                .thenReturn(adminResponse);

        mockMvc.perform(get(ME_URL)
                        .with(jwt()
                                .jwt(token -> token
                                        .subject(USER_ID.toString())
                                        .claim("role", "ADMIN"))
                                .authorities(
                                        new SimpleGrantedAuthority("ROLE_ADMIN")
                                )))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));

        verify(authService).getCurrentUser(USER_ID);
    }

    // Verifies that missing authenticated accounts return HTTP 401.
    @Test
    void shouldRejectMissingAuthenticatedUser() throws Exception {

        UserNotFoundException exception =
                new UserNotFoundException();

        when(authService.getCurrentUser(USER_ID))
                .thenThrow(exception);

        ResultActions result = mockMvc.perform(get(ME_URL)
                        .with(jwt()
                                .jwt(token -> token
                                        .subject(USER_ID.toString())
                                        .claim("role", "USER"))
                                .authorities(
                                        new SimpleGrantedAuthority("ROLE_USER")
                                )))
                .andExpect(status().isUnauthorized());

        assertErrorResponse(
                result,
                401,
                exception.getMessage(),
                ME_URL
        );

        verify(authService).getCurrentUser(USER_ID);
    }

    // Verifies that account retrieval requires authentication.
    @Test
    void shouldRejectUnauthenticatedCurrentUserRequest() throws Exception {

        ResultActions result = mockMvc.perform(get(ME_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer"
                ))
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ));

        assertErrorResponse(
                result,
                401,
                AUTHENTICATION_ERROR_MESSAGE,
                ME_URL
        );

        verifyNoInteractions(authService);
    }

    // Verifies that invalid bearer tokens are rejected by the security filter.
    @Test
    void shouldRejectInvalidAccessToken() throws Exception {

        String invalidToken = "invalid-access-token";

        when(jwtDecoder.decode(invalidToken))
                .thenThrow(new BadJwtException("Invalid JWT"));

        ResultActions result = mockMvc.perform(get(ME_URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + invalidToken
                        ))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer"
                ))
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ));

        assertErrorResponse(
                result,
                401,
                AUTHENTICATION_ERROR_MESSAGE,
                ME_URL
        );

        verify(jwtDecoder).decode(invalidToken);

        verifyNoInteractions(authService);
    }

    // Verifies that bearer authentication reaches the controller through the JWT filter.
    @Test
    void shouldAuthenticateUsingBearerToken() throws Exception {

        Jwt decodedJwt = createDecodedJwt(
                ACCESS_TOKEN,
                USER_ID,
                UserRole.USER
        );

        when(jwtDecoder.decode(ACCESS_TOKEN))
                .thenReturn(decodedJwt);

        when(authService.getCurrentUser(USER_ID))
                .thenReturn(userResponse);

        mockMvc.perform(get(ME_URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + ACCESS_TOKEN
                        ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id")
                        .value(USER_ID.intValue()))
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ));

        verify(jwtDecoder).decode(ACCESS_TOKEN);

        verify(authService).getCurrentUser(USER_ID);
    }

    // Verifies that a normal user's JWT cannot access administrator routes.
    @Test
    void shouldRejectUserAccessToAdminRoutes() throws Exception {

        String adminUrl = "/api/v1/admin/test";

        Jwt decodedJwt = createDecodedJwt(
                ACCESS_TOKEN,
                USER_ID,
                UserRole.USER
        );

        when(jwtDecoder.decode(ACCESS_TOKEN))
                .thenReturn(decodedJwt);

        ResultActions result = mockMvc.perform(get(adminUrl)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + ACCESS_TOKEN
                        ))
                .andExpect(status().isForbidden())
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ));

        assertErrorResponse(
                result,
                403,
                "You do not have permission to access this resource",
                adminUrl
        );

        verify(jwtDecoder).decode(ACCESS_TOKEN);

        verifyNoInteractions(authService);
    }

    // Verifies that administrator authority passes the administrator security rule.
    @Test
    void shouldAllowAdminThroughAdminSecurityRule() throws Exception {

        Jwt decodedJwt = createDecodedJwt(
                ACCESS_TOKEN,
                USER_ID,
                UserRole.ADMIN
        );

        when(jwtDecoder.decode(ACCESS_TOKEN))
                .thenReturn(decodedJwt);

        mockMvc.perform(get("/api/v1/admin/test")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + ACCESS_TOKEN
                        ))
                .andExpect(status().isNotFound());

        verify(jwtDecoder).decode(ACCESS_TOKEN);

        verifyNoInteractions(authService);
    }

    // Verifies that an invalid bearer token is rejected even on a public endpoint.
    @Test
    void shouldRejectInvalidBearerTokenOnPublicEndpoint() throws Exception {

        String invalidToken = "invalid-access-token";

        when(jwtDecoder.decode(invalidToken))
                .thenThrow(new BadJwtException("Invalid JWT"));

        ResultActions result = mockMvc.perform(post(LOGIN_URL)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + invalidToken
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                loginRequest
                        )))
                .andExpect(status().isUnauthorized());

        assertErrorResponse(
                result,
                401,
                AUTHENTICATION_ERROR_MESSAGE,
                LOGIN_URL
        );

        verifyNoInteractions(authService);
    }

    // Verifies that refresh token request logging does not expose the raw token.
    @Test
    void shouldRedactRefreshTokenRequestDetails() {

        org.junit.jupiter.api.Assertions.assertEquals(
                "RefreshTokenRequestDto[REDACTED]",
                refreshTokenRequest.toString()
        );

        org.junit.jupiter.api.Assertions.assertFalse(
                refreshTokenRequest.toString().contains(REFRESH_TOKEN)
        );
    }

    // Sends a JSON POST request to the supplied authentication endpoint.
    private ResultActions performPost(
            String url,
            Object request) throws Exception {

        return mockMvc.perform(post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    // Verifies the authentication response and sensitive field exclusions.
    private void assertAuthResponse(
            ResultActions result,
            String expectedAccessToken,
            String expectedRefreshToken) throws Exception {

        result
                .andExpect(content().contentTypeCompatibleWith(
                        MediaType.APPLICATION_JSON
                ))
                .andExpect(header().string(
                        HttpHeaders.CACHE_CONTROL,
                        "no-store"
                ))
                .andExpect(jsonPath("$.accessToken")
                        .value(expectedAccessToken))
                .andExpect(jsonPath("$.refreshToken")
                        .value(expectedRefreshToken))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn")
                        .value((int) ACCESS_TOKEN_EXPIRATION))
                .andExpect(jsonPath("$.refreshTokenExpiresAt").exists())
                .andExpect(jsonPath("$.user.id")
                        .value(USER_ID.intValue()))
                .andExpect(jsonPath("$.user.name").value(USER_NAME))
                .andExpect(jsonPath("$.user.email").value(EMAIL))
                .andExpect(jsonPath("$.user.role").value("USER"))
                .andExpect(jsonPath("$.user.createdAt").exists())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    // Verifies the standardized API error response.
    private void assertErrorResponse(
            ResultActions result,
            int expectedStatus,
            String expectedMessage,
            String expectedPath) throws Exception {

        result
                .andExpect(content().contentTypeCompatibleWith(
                        MediaType.APPLICATION_JSON
                ))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.message").value(expectedMessage))
                .andExpect(jsonPath("$.path").value(expectedPath))
                .andExpect(jsonPath("$.validationErrors").isMap());
    }

    // Verifies that invalid requests are rejected before reaching the service.
    private void assertValidationFailure(
            String url,
            Object request,
            String field,
            String expectedMessage) throws Exception {

        ResultActions result = performPost(url, request)
                .andExpect(status().isBadRequest());

        assertErrorResponse(
                result,
                400,
                VALIDATION_ERROR_MESSAGE,
                url
        );

        result.andExpect(
                jsonPath("$.validationErrors." + field)
                        .value(expectedMessage)
        );

        verifyNoInteractions(authService);
    }

    // Creates a decoded JWT fixture for testing the bearer authentication filter.
    private Jwt createDecodedJwt(
            String token,
            Long userId,
            UserRole role) {

        Instant now = Instant.now();

        return Jwt.withTokenValue(token)
                .header("alg", "HS256")
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .claim("role", role.name())
                .build();
    }
}