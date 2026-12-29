package com.mindshelf.auth;

import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.LoginRequestDto;
import com.mindshelf.auth.dto.RefreshTokenRequestDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.auth.dto.UserResponseDto;
import com.mindshelf.auth.exception.EmailAlreadyExistsException;
import com.mindshelf.auth.exception.InvalidCredentialsException;
import com.mindshelf.auth.exception.UserNotFoundException;
import com.mindshelf.auth.token.RefreshTokenException;
import com.mindshelf.auth.token.RefreshTokenResult;
import com.mindshelf.auth.token.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies authentication, registration and session management logic.
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Long USER_ID = 1L;

    private static final String USER_NAME = "MindShelf User";

    private static final String EMAIL = "user@example.com";

    private static final String PASSWORD = "MindShelf@123";

    private static final String PASSWORD_HASH = "test-password-hash";

    private static final String DUMMY_PASSWORD_HASH = "dummy-password-hash";

    private static final String ACCESS_TOKEN = "test-access-token";

    private static final String REFRESH_TOKEN = "a".repeat(43);

    private static final String NEW_REFRESH_TOKEN = "b".repeat(43);

    private static final String NEW_ACCESS_TOKEN = "new-access-token";

    private static final long ACCESS_TOKEN_EXPIRATION = 900L;

    private static final Instant CREATED_AT =
            Instant.parse("2026-01-01T10:00:00Z");

    private static final String INVALID_TOKEN_MESSAGE =
            "Invalid or expired refresh token";

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private User user;

    private AuthService authService;

    private Instant refreshTokenExpiresAt;

    // Initializes the service with a configured dummy password hash.
    @BeforeEach
    void setUp() {

        when(passwordEncoder.encode(anyString()))
                .thenReturn(DUMMY_PASSWORD_HASH);

        authService = new AuthService(
                userRepository,
                passwordEncoder,
                jwtService,
                refreshTokenService
        );

        clearInvocations(passwordEncoder);

        refreshTokenExpiresAt =
                Instant.now().plusSeconds(604800);
    }

    // Verifies that service initialization generates a dummy password hash.
    @Test
    void shouldInitializeDummyPasswordHash() {

        PasswordEncoder encoder = mock(PasswordEncoder.class);

        when(encoder.encode(anyString()))
                .thenReturn(DUMMY_PASSWORD_HASH);

        new AuthService(
                userRepository,
                encoder,
                jwtService,
                refreshTokenService
        );

        ArgumentCaptor<String> captor =
                ArgumentCaptor.forClass(String.class);

        verify(encoder).encode(captor.capture());

        assertDoesNotThrow(
                () -> UUID.fromString(captor.getValue())
        );
    }

    // Verifies that a new user can register successfully.
    @Test
    void shouldRegisterNewUser() {

        mockSuccessfulRegistration(PASSWORD);

        AuthResponseDto response =
                authService.register(createRegisterRequest());

        assertAuthResponse(
                response,
                ACCESS_TOKEN,
                REFRESH_TOKEN
        );

        verify(userRepository)
                .existsByEmail(EMAIL);

        verify(userRepository)
                .saveAndFlush(any(User.class));

        verify(refreshTokenService)
                .createRefreshToken(user);

        verify(jwtService)
                .generateAccessToken(user);
    }

    // Verifies that registration stores the supplied user details.
    @Test
    void shouldPersistRegisteredUserDetails() {

        mockSuccessfulRegistration(PASSWORD);

        authService.register(createRegisterRequest());

        User savedUser = captureRegisteredUser();

        assertEquals(USER_NAME, savedUser.getName());
        assertEquals(EMAIL, savedUser.getEmail());
        assertEquals(PASSWORD_HASH, savedUser.getPasswordHash());
    }

    // Verifies that registration normalizes uppercase email addresses.
    @Test
    void shouldNormalizeEmailDuringRegistration() {

        mockSuccessfulRegistration(PASSWORD);

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                "USER@EXAMPLE.COM",
                PASSWORD
        );

        authService.register(request);

        User savedUser = captureRegisteredUser();

        assertEquals(EMAIL, savedUser.getEmail());

        verify(userRepository)
                .existsByEmail(EMAIL);
    }

    // Verifies that registration removes surrounding email whitespace.
    @Test
    void shouldStripEmailWhitespaceDuringRegistration() {

        mockSuccessfulRegistration(PASSWORD);

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                "  user@example.com  ",
                PASSWORD
        );

        authService.register(request);

        User savedUser = captureRegisteredUser();

        assertEquals(EMAIL, savedUser.getEmail());

        verify(userRepository)
                .existsByEmail(EMAIL);
    }

    // Verifies that registration removes surrounding name whitespace.
    @Test
    void shouldStripNameWhitespaceDuringRegistration() {

        mockSuccessfulRegistration(PASSWORD);

        RegisterRequestDto request = new RegisterRequestDto(
                "  MindShelf User  ",
                EMAIL,
                PASSWORD
        );

        authService.register(request);

        User savedUser = captureRegisteredUser();

        assertEquals(USER_NAME, savedUser.getName());
    }

    // Verifies that registration preserves whitespace inside a name.
    @Test
    void shouldPreserveInternalNameWhitespace() {

        mockSuccessfulRegistration(PASSWORD);

        RegisterRequestDto request = new RegisterRequestDto(
                "  MindShelf   User  ",
                EMAIL,
                PASSWORD
        );

        authService.register(request);

        User savedUser = captureRegisteredUser();

        assertEquals(
                "MindShelf   User",
                savedUser.getName()
        );
    }

    // Verifies that registration stores an encoded password.
    @Test
    void shouldEncodePasswordDuringRegistration() {

        mockSuccessfulRegistration(PASSWORD);

        authService.register(createRegisterRequest());

        User savedUser = captureRegisteredUser();

        verify(passwordEncoder)
                .encode(PASSWORD);

        assertEquals(
                PASSWORD_HASH,
                savedUser.getPasswordHash()
        );

        assertNotEquals(
                PASSWORD,
                savedUser.getPasswordHash()
        );
    }

    // Verifies that registration does not modify password whitespace.
    @Test
    void shouldPreservePasswordWhitespaceDuringRegistration() {

        String passwordWithWhitespace =
                "  MindShelf@123  ";

        mockSuccessfulRegistration(passwordWithWhitespace);

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                passwordWithWhitespace
        );

        authService.register(request);

        verify(passwordEncoder)
                .encode(passwordWithWhitespace);

        verify(passwordEncoder, never())
                .encode(PASSWORD);
    }

    // Verifies that newly registered users receive the default user role.
    @Test
    void shouldAssignDefaultRoleDuringRegistration() {

        mockSuccessfulRegistration(PASSWORD);

        authService.register(createRegisterRequest());

        User savedUser = captureRegisteredUser();

        assertEquals(
                UserRole.USER,
                savedUser.getRole()
        );
    }

    // Verifies that registration follows the expected operation order.
    @Test
    void shouldPerformRegistrationOperationsInCorrectOrder() {

        mockSuccessfulRegistration(PASSWORD);

        authService.register(createRegisterRequest());

        InOrder inOrder = inOrder(
                userRepository,
                passwordEncoder,
                refreshTokenService,
                jwtService
        );

        inOrder.verify(userRepository)
                .existsByEmail(EMAIL);

        inOrder.verify(passwordEncoder)
                .encode(PASSWORD);

        inOrder.verify(userRepository)
                .saveAndFlush(any(User.class));

        inOrder.verify(refreshTokenService)
                .createRefreshToken(user);

        inOrder.verify(jwtService)
                .generateAccessToken(user);

        inOrder.verify(jwtService)
                .getAccessTokenExpiration();
    }

    // Verifies that registration rejects an already registered email.
    @Test
    void shouldRejectDuplicateEmailDuringRegistration() {

        when(userRepository.existsByEmail(EMAIL))
                .thenReturn(true);

        assertThrows(
                EmailAlreadyExistsException.class,
                () -> authService.register(createRegisterRequest())
        );

        verify(userRepository, never())
                .saveAndFlush(any(User.class));

        verifyNoInteractions(
                passwordEncoder,
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that duplicate email checks use the normalized email.
    @Test
    void shouldRejectDuplicateEmailAfterNormalization() {

        when(userRepository.existsByEmail(EMAIL))
                .thenReturn(true);

        RegisterRequestDto request = new RegisterRequestDto(
                USER_NAME,
                "  USER@EXAMPLE.COM  ",
                PASSWORD
        );

        assertThrows(
                EmailAlreadyExistsException.class,
                () -> authService.register(request)
        );

        verify(userRepository)
                .existsByEmail(EMAIL);

        verify(userRepository, never())
                .saveAndFlush(any(User.class));

        verifyNoInteractions(
                passwordEncoder,
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that database uniqueness conflicts become duplicate email errors.
    @Test
    void shouldHandleDuplicateEmailDatabaseConflict() {

        mockRegistrationBeforeSave();

        SQLException sqlException = new SQLException(
                "Duplicate email",
                "23505"
        );

        DataIntegrityViolationException databaseException =
                new DataIntegrityViolationException(
                        "Unique constraint violation",
                        sqlException
                );

        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(databaseException);

        assertThrows(
                EmailAlreadyExistsException.class,
                () -> authService.register(createRegisterRequest())
        );

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that nested SQL uniqueness violations are recognized.
    @Test
    void shouldHandleNestedUniqueConstraintViolation() {

        mockRegistrationBeforeSave();

        SQLException sqlException = new SQLException(
                "Duplicate email",
                "23505"
        );

        RuntimeException nestedException =
                new RuntimeException(sqlException);

        DataIntegrityViolationException databaseException =
                new DataIntegrityViolationException(
                        "Database constraint violation",
                        nestedException
                );

        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(databaseException);

        assertThrows(
                EmailAlreadyExistsException.class,
                () -> authService.register(createRegisterRequest())
        );

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that unrelated database constraint errors are propagated.
    @Test
    void shouldPropagateNonUniqueConstraintViolation() {

        mockRegistrationBeforeSave();

        SQLException sqlException = new SQLException(
                "Not-null constraint violation",
                "23502"
        );

        DataIntegrityViolationException databaseException =
                new DataIntegrityViolationException(
                        "Database constraint violation",
                        sqlException
                );

        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(databaseException);

        DataIntegrityViolationException exception = assertThrows(
                DataIntegrityViolationException.class,
                () -> authService.register(createRegisterRequest())
        );

        assertSame(databaseException, exception);

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that database errors without SQL causes are propagated.
    @Test
    void shouldPropagateDatabaseErrorWithoutSqlCause() {

        mockRegistrationBeforeSave();

        DataIntegrityViolationException databaseException =
                new DataIntegrityViolationException(
                        "Unexpected database error"
                );

        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(databaseException);

        DataIntegrityViolationException exception = assertThrows(
                DataIntegrityViolationException.class,
                () -> authService.register(createRegisterRequest())
        );

        assertSame(databaseException, exception);

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that registration stops when refresh token creation fails.
    @Test
    void shouldPropagateRefreshTokenCreationFailureDuringRegistration() {

        mockRegistrationBeforeSave();

        when(userRepository.saveAndFlush(any(User.class)))
                .thenReturn(user);

        RefreshTokenException tokenException =
                new RefreshTokenException(INVALID_TOKEN_MESSAGE);

        when(refreshTokenService.createRefreshToken(user))
                .thenThrow(tokenException);

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> authService.register(createRegisterRequest())
        );

        assertSame(tokenException, exception);

        verifyNoInteractions(jwtService);
    }

    // Verifies that valid credentials create an authenticated session.
    @Test
    void shouldLoginWithValidCredentials() {

        mockSuccessfulLogin(PASSWORD);

        AuthResponseDto response =
                authService.login(createLoginRequest());

        assertAuthResponse(
                response,
                ACCESS_TOKEN,
                REFRESH_TOKEN
        );

        verify(userRepository)
                .findByEmail(EMAIL);

        verify(passwordEncoder)
                .matches(PASSWORD, PASSWORD_HASH);

        verify(refreshTokenService)
                .createRefreshToken(user);
    }

    // Verifies that login normalizes uppercase email addresses.
    @Test
    void shouldNormalizeEmailDuringLogin() {

        mockSuccessfulLogin(PASSWORD);

        LoginRequestDto request = new LoginRequestDto(
                "USER@EXAMPLE.COM",
                PASSWORD
        );

        AuthResponseDto response =
                authService.login(request);

        assertEquals(ACCESS_TOKEN, response.accessToken());

        verify(userRepository)
                .findByEmail(EMAIL);
    }

    // Verifies that login removes surrounding email whitespace.
    @Test
    void shouldStripEmailWhitespaceDuringLogin() {

        mockSuccessfulLogin(PASSWORD);

        LoginRequestDto request = new LoginRequestDto(
                "  user@example.com  ",
                PASSWORD
        );

        authService.login(request);

        verify(userRepository)
                .findByEmail(EMAIL);
    }

    // Verifies that login preserves the supplied password whitespace.
    @Test
    void shouldPreservePasswordWhitespaceDuringLogin() {

        String passwordWithWhitespace =
                "  MindShelf@123  ";

        mockSuccessfulLogin(passwordWithWhitespace);

        LoginRequestDto request = new LoginRequestDto(
                EMAIL,
                passwordWithWhitespace
        );

        authService.login(request);

        verify(passwordEncoder)
                .matches(
                        passwordWithWhitespace,
                        PASSWORD_HASH
                );

        verify(passwordEncoder, never())
                .matches(PASSWORD, PASSWORD_HASH);
    }

    // Verifies that login checks passwords before issuing tokens.
    @Test
    void shouldPerformLoginOperationsInCorrectOrder() {

        mockSuccessfulLogin(PASSWORD);

        authService.login(createLoginRequest());

        InOrder inOrder = inOrder(
                userRepository,
                passwordEncoder,
                refreshTokenService,
                jwtService
        );

        inOrder.verify(userRepository)
                .findByEmail(EMAIL);

        inOrder.verify(passwordEncoder)
                .matches(PASSWORD, PASSWORD_HASH);

        inOrder.verify(refreshTokenService)
                .createRefreshToken(user);

        inOrder.verify(jwtService)
                .generateAccessToken(user);
    }

    // Verifies that login does not modify the stored user account.
    @Test
    void shouldNotPersistUserDuringLogin() {

        mockSuccessfulLogin(PASSWORD);

        authService.login(createLoginRequest());

        verify(userRepository, never())
                .save(any(User.class));

        verify(userRepository, never())
                .saveAndFlush(any(User.class));

        verify(passwordEncoder, never())
                .encode(anyString());
    }

    // Verifies that an incorrect password prevents authentication.
    @Test
    void shouldRejectIncorrectPassword() {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(user));

        when(user.getPasswordHash())
                .thenReturn(PASSWORD_HASH);

        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH))
                .thenReturn(false);

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(createLoginRequest())
        );

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that login rejects an unregistered email address.
    @Test
    void shouldRejectUnknownUser() {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.empty());

        when(passwordEncoder.matches(
                PASSWORD,
                DUMMY_PASSWORD_HASH
        )).thenReturn(false);

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(createLoginRequest())
        );

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that unknown users still trigger password verification.
    @Test
    void shouldVerifyDummyPasswordHashForUnknownUser() {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.empty());

        when(passwordEncoder.matches(
                PASSWORD,
                DUMMY_PASSWORD_HASH
        )).thenReturn(false);

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(createLoginRequest())
        );

        verify(passwordEncoder)
                .matches(PASSWORD, DUMMY_PASSWORD_HASH);

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that matching the dummy hash cannot authenticate an unknown user.
    @Test
    void shouldRejectUnknownUserEvenWhenDummyPasswordMatches() {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.empty());

        when(passwordEncoder.matches(
                PASSWORD,
                DUMMY_PASSWORD_HASH
        )).thenReturn(true);

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(createLoginRequest())
        );

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that unknown users and incorrect passwords share an error message.
    @Test
    void shouldReturnSameErrorForUnknownUserAndIncorrectPassword() {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(user))
                .thenReturn(Optional.empty());

        when(user.getPasswordHash())
                .thenReturn(PASSWORD_HASH);

        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH))
                .thenReturn(false);

        when(passwordEncoder.matches(
                PASSWORD,
                DUMMY_PASSWORD_HASH
        )).thenReturn(false);

        InvalidCredentialsException incorrectPassword =
                assertThrows(
                        InvalidCredentialsException.class,
                        () -> authService.login(createLoginRequest())
                );

        InvalidCredentialsException unknownUser =
                assertThrows(
                        InvalidCredentialsException.class,
                        () -> authService.login(createLoginRequest())
                );

        assertEquals(
                incorrectPassword.getMessage(),
                unknownUser.getMessage()
        );

        verifyNoInteractions(
                refreshTokenService,
                jwtService
        );
    }

    // Verifies that successful administrator login preserves the user role.
    @Test
    void shouldPreserveAdminRoleDuringLogin() {

        mockSuccessfulLogin(PASSWORD);

        when(user.getRole())
                .thenReturn(UserRole.ADMIN);

        AuthResponseDto response =
                authService.login(createLoginRequest());

        assertEquals(
                UserRole.ADMIN,
                response.user().role()
        );
    }

    // Verifies that login stops when refresh token creation fails.
    @Test
    void shouldPropagateRefreshTokenCreationFailureDuringLogin() {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(user));

        when(user.getPasswordHash())
                .thenReturn(PASSWORD_HASH);

        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH))
                .thenReturn(true);

        RefreshTokenException tokenException =
                new RefreshTokenException(INVALID_TOKEN_MESSAGE);

        when(refreshTokenService.createRefreshToken(user))
                .thenThrow(tokenException);

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> authService.login(createLoginRequest())
        );

        assertSame(tokenException, exception);

        verifyNoInteractions(jwtService);
    }

    // Verifies that a valid refresh token produces new authentication tokens.
    @Test
    void shouldRefreshAuthenticationTokens() {

        mockSuccessfulRefresh();

        AuthResponseDto response = authService.refresh(
                new RefreshTokenRequestDto(REFRESH_TOKEN)
        );

        assertAuthResponse(
                response,
                NEW_ACCESS_TOKEN,
                NEW_REFRESH_TOKEN
        );

        assertNotEquals(
                REFRESH_TOKEN,
                response.refreshToken()
        );

        verify(refreshTokenService)
                .rotateRefreshToken(REFRESH_TOKEN);

        verify(jwtService)
                .generateAccessToken(user);
    }

    // Verifies that refresh preserves the expiration returned by token rotation.
    @Test
    void shouldPreserveSessionExpirationDuringRefresh() {

        mockSuccessfulRefresh();

        AuthResponseDto response = authService.refresh(
                new RefreshTokenRequestDto(REFRESH_TOKEN)
        );

        assertEquals(
                refreshTokenExpiresAt,
                response.refreshTokenExpiresAt()
        );
    }

    // Verifies that refresh uses the user returned by token rotation.
    @Test
    void shouldUseRotatedTokenOwnerDuringRefresh() {

        mockSuccessfulRefresh();

        AuthResponseDto response = authService.refresh(
                new RefreshTokenRequestDto(REFRESH_TOKEN)
        );

        verify(jwtService)
                .generateAccessToken(user);

        assertEquals(USER_ID, response.user().id());
        assertEquals(EMAIL, response.user().email());
    }

    // Verifies that refresh does not require password verification.
    @Test
    void shouldNotVerifyPasswordDuringRefresh() {

        mockSuccessfulRefresh();

        authService.refresh(
                new RefreshTokenRequestDto(REFRESH_TOKEN)
        );

        verifyNoInteractions(
                passwordEncoder,
                userRepository
        );
    }

    // Verifies that refresh rotates the token before generating an access token.
    @Test
    void shouldRotateTokenBeforeGeneratingAccessToken() {

        mockSuccessfulRefresh();

        authService.refresh(
                new RefreshTokenRequestDto(REFRESH_TOKEN)
        );

        InOrder inOrder = inOrder(
                refreshTokenService,
                jwtService
        );

        inOrder.verify(refreshTokenService)
                .rotateRefreshToken(REFRESH_TOKEN);

        inOrder.verify(jwtService)
                .generateAccessToken(user);
    }

    // Verifies that failed token rotation prevents access token generation.
    @Test
    void shouldRejectInvalidRefreshToken() {

        RefreshTokenException tokenException =
                new RefreshTokenException(INVALID_TOKEN_MESSAGE);

        when(refreshTokenService.rotateRefreshToken(REFRESH_TOKEN))
                .thenThrow(tokenException);

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> authService.refresh(
                        new RefreshTokenRequestDto(REFRESH_TOKEN)
                )
        );

        assertSame(tokenException, exception);

        verifyNoInteractions(
                jwtService,
                passwordEncoder,
                userRepository
        );
    }

    // Verifies that refresh delegates rotation without creating another session.
    @Test
    void shouldNotCreateIndependentSessionDuringRefresh() {

        mockSuccessfulRefresh();

        authService.refresh(
                new RefreshTokenRequestDto(REFRESH_TOKEN)
        );

        verify(refreshTokenService)
                .rotateRefreshToken(REFRESH_TOKEN);

        verify(refreshTokenService, never())
                .createRefreshToken(any(User.class));
    }

    // Verifies that logout revokes the submitted refresh token session.
    @Test
    void shouldLogoutSuccessfully() {

        authService.logout(
                new RefreshTokenRequestDto(REFRESH_TOKEN)
        );

        verify(refreshTokenService)
                .revokeRefreshToken(REFRESH_TOKEN);

        verifyNoInteractions(
                jwtService,
                passwordEncoder,
                userRepository
        );
    }

    // Verifies that logout does not issue replacement tokens.
    @Test
    void shouldNotGenerateTokensDuringLogout() {

        authService.logout(
                new RefreshTokenRequestDto(REFRESH_TOKEN)
        );

        verify(refreshTokenService, never())
                .createRefreshToken(any(User.class));

        verify(refreshTokenService, never())
                .rotateRefreshToken(anyString());

        verifyNoInteractions(jwtService);
    }

    // Verifies that logout delegates repeated revocation requests.
    @Test
    void shouldDelegateRepeatedLogoutRequests() {

        RefreshTokenRequestDto request =
                new RefreshTokenRequestDto(REFRESH_TOKEN);

        authService.logout(request);
        authService.logout(request);

        verify(refreshTokenService, times(2))
                .revokeRefreshToken(REFRESH_TOKEN);

        verifyNoInteractions(jwtService);
    }

    // Verifies that logout propagates refresh token validation errors.
    @Test
    void shouldPropagateLogoutFailure() {

        RefreshTokenException tokenException =
                new RefreshTokenException(INVALID_TOKEN_MESSAGE);

        doThrow(tokenException)
                .when(refreshTokenService)
                .revokeRefreshToken(REFRESH_TOKEN);

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> authService.logout(
                        new RefreshTokenRequestDto(REFRESH_TOKEN)
                )
        );

        assertSame(tokenException, exception);

        verifyNoInteractions(jwtService);
    }

    // Verifies that an existing authenticated user can retrieve account details.
    @Test
    void shouldReturnCurrentUserDetails() {

        mockUserDetails();

        when(userRepository.findById(USER_ID))
                .thenReturn(Optional.of(user));

        UserResponseDto response =
                authService.getCurrentUser(USER_ID);

        assertUserResponse(response);

        verify(userRepository)
                .findById(USER_ID);

        verifyNoInteractions(
                passwordEncoder,
                jwtService,
                refreshTokenService
        );
    }

    // Verifies that account retrieval rejects a missing user.
    @Test
    void shouldRejectCurrentUserWhenAccountDoesNotExist() {

        when(userRepository.findById(USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                UserNotFoundException.class,
                () -> authService.getCurrentUser(USER_ID)
        );

        verifyNoInteractions(
                passwordEncoder,
                jwtService,
                refreshTokenService
        );
    }

    // Verifies that public user mapping does not access the password hash.
    @Test
    void shouldNotAccessPasswordHashWhenReturningCurrentUser() {

        mockUserDetails();

        when(userRepository.findById(USER_ID))
                .thenReturn(Optional.of(user));

        authService.getCurrentUser(USER_ID);

        verify(user, never())
                .getPasswordHash();
    }

    // Verifies that registration request logging redacts credentials.
    @Test
    void shouldRedactRegistrationRequestDetails() {

        RegisterRequestDto request = createRegisterRequest();

        assertEquals(
                "RegisterRequestDto[REDACTED]",
                request.toString()
        );

        assertFalse(request.toString().contains(PASSWORD));
        assertFalse(request.toString().contains(EMAIL));
    }

    // Verifies that login request logging redacts credentials.
    @Test
    void shouldRedactLoginRequestDetails() {

        LoginRequestDto request = createLoginRequest();

        assertEquals(
                "LoginRequestDto[REDACTED]",
                request.toString()
        );

        assertFalse(request.toString().contains(PASSWORD));
        assertFalse(request.toString().contains(EMAIL));
    }

    // Verifies that authentication response logging redacts issued tokens.
    @Test
    void shouldRedactAuthenticationResponseDetails() {

        mockSuccessfulLogin(PASSWORD);

        AuthResponseDto response =
                authService.login(createLoginRequest());

        assertEquals(
                "AuthResponseDto[REDACTED]",
                response.toString()
        );

        assertFalse(response.toString().contains(ACCESS_TOKEN));
        assertFalse(response.toString().contains(REFRESH_TOKEN));
        assertFalse(response.toString().contains(EMAIL));
    }

    // Creates a valid registration request.
    private RegisterRequestDto createRegisterRequest() {

        return new RegisterRequestDto(
                USER_NAME,
                EMAIL,
                PASSWORD
        );
    }

    // Creates a valid login request.
    private LoginRequestDto createLoginRequest() {

        return new LoginRequestDto(
                EMAIL,
                PASSWORD
        );
    }

    // Configures registration dependencies before user persistence.
    private void mockRegistrationBeforeSave() {

        when(userRepository.existsByEmail(EMAIL))
                .thenReturn(false);

        when(passwordEncoder.encode(PASSWORD))
                .thenReturn(PASSWORD_HASH);
    }

    // Configures the dependencies required for successful registration.
    private void mockSuccessfulRegistration(String password) {

        when(userRepository.existsByEmail(EMAIL))
                .thenReturn(false);

        when(passwordEncoder.encode(password))
                .thenReturn(PASSWORD_HASH);

        when(userRepository.saveAndFlush(any(User.class)))
                .thenReturn(user);

        mockSuccessfulSessionCreation();
    }

    // Configures the dependencies required for successful login.
    private void mockSuccessfulLogin(String password) {

        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.of(user));

        when(user.getPasswordHash())
                .thenReturn(PASSWORD_HASH);

        when(passwordEncoder.matches(password, PASSWORD_HASH))
                .thenReturn(true);

        mockSuccessfulSessionCreation();
    }

    // Configures successful refresh and access token issuance.
    private void mockSuccessfulSessionCreation() {

        mockUserDetails();

        when(refreshTokenService.createRefreshToken(user))
                .thenReturn(
                        new RefreshTokenResult(
                                REFRESH_TOKEN,
                                user,
                                refreshTokenExpiresAt
                        )
                );

        when(jwtService.generateAccessToken(user))
                .thenReturn(ACCESS_TOKEN);

        when(jwtService.getAccessTokenExpiration())
                .thenReturn(ACCESS_TOKEN_EXPIRATION);
    }

    // Configures successful refresh token rotation.
    private void mockSuccessfulRefresh() {

        mockUserDetails();

        when(refreshTokenService.rotateRefreshToken(REFRESH_TOKEN))
                .thenReturn(
                        new RefreshTokenResult(
                                NEW_REFRESH_TOKEN,
                                user,
                                refreshTokenExpiresAt
                        )
                );

        when(jwtService.generateAccessToken(user))
                .thenReturn(NEW_ACCESS_TOKEN);

        when(jwtService.getAccessTokenExpiration())
                .thenReturn(ACCESS_TOKEN_EXPIRATION);
    }

    // Configures the public-facing details of an authenticated user.
    private void mockUserDetails() {

        when(user.getId())
                .thenReturn(USER_ID);

        when(user.getName())
                .thenReturn(USER_NAME);

        when(user.getEmail())
                .thenReturn(EMAIL);

        when(user.getRole())
                .thenReturn(UserRole.USER);

        when(user.getCreatedAt())
                .thenReturn(CREATED_AT);
    }

    // Captures the user entity submitted for registration.
    private User captureRegisteredUser() {

        ArgumentCaptor<User> captor =
                ArgumentCaptor.forClass(User.class);

        verify(userRepository)
                .saveAndFlush(captor.capture());

        return captor.getValue();
    }

    // Verifies the authentication response and its associated user details.
    private void assertAuthResponse(
            AuthResponseDto response,
            String expectedAccessToken,
            String expectedRefreshToken) {

        assertNotNull(response);

        assertEquals(
                expectedAccessToken,
                response.accessToken()
        );

        assertEquals(
                expectedRefreshToken,
                response.refreshToken()
        );

        assertEquals("Bearer", response.tokenType());

        assertEquals(
                ACCESS_TOKEN_EXPIRATION,
                response.expiresIn()
        );

        assertEquals(
                refreshTokenExpiresAt,
                response.refreshTokenExpiresAt()
        );

        assertUserResponse(response.user());
    }

    // Verifies the public-facing user response fields.
    private void assertUserResponse(UserResponseDto response) {

        assertNotNull(response);
        assertEquals(USER_ID, response.id());
        assertEquals(USER_NAME, response.name());
        assertEquals(EMAIL, response.email());
        assertEquals(UserRole.USER, response.role());
        assertEquals(CREATED_AT, response.createdAt());
    }
}