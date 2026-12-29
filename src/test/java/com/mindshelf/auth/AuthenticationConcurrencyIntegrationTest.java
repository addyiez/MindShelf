package com.mindshelf.auth;

import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.LoginRequestDto;
import com.mindshelf.auth.dto.RefreshTokenRequestDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.auth.exception.EmailAlreadyExistsException;
import com.mindshelf.auth.token.RefreshTokenException;
import com.mindshelf.auth.token.RefreshTokenService;
import com.mindshelf.support.MockAiServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

// Verifies concurrent authentication operations and database transaction safety.
@SpringBootTest
@ActiveProfiles("test")
@MockAiServices
class AuthenticationConcurrencyIntegrationTest {

    private static final String USER_NAME =
            "MindShelf Concurrency User";

    private static final String PASSWORD =
            "MindShelf@123";

    private static final String TEST_DATABASE =
            "mindshelf_test";

    private static final String INVALID_TOKEN_MESSAGE =
            "Invalid or expired refresh token";

    private static final long TIMEOUT_SECONDS = 30L;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private final List<String> testEmails = new ArrayList<>();

    private ExecutorService executorService;

    private String email;

    // Initializes independent test data and concurrent workers.
    @BeforeEach
    void setUp() {

        assertTestDatabase();

        testEmails.clear();

        email = generateEmail();

        executorService = Executors.newFixedThreadPool(2);
    }

    // Stops concurrent workers before removing test accounts.
    @AfterEach
    void tearDown() throws InterruptedException {

        if (executorService != null) {

            executorService.shutdownNow();

            assertTrue(
                    executorService.awaitTermination(
                            TIMEOUT_SECONDS,
                            TimeUnit.SECONDS
                    ),
                    "Concurrent workers did not terminate"
            );
        }

        assertTestDatabase();

        for (String testEmail : testEmails) {

            jdbcTemplate.update("""
                    DELETE FROM refresh_tokens
                    WHERE user_id IN (
                        SELECT id FROM users WHERE email = ?
                    )
                    """, testEmail);

            jdbcTemplate.update("""
                    DELETE FROM users
                    WHERE email = ?
                    """, testEmail);
        }

        testEmails.clear();
    }

    // Verifies that simultaneous registration cannot create duplicate accounts.
    @Test
    void shouldPreventConcurrentDuplicateRegistration()
            throws Exception {

        RegisterRequestDto request = createRegisterRequest(email);

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> authService.register(request),
                        () -> authService.register(request)
                );

        assertOneSuccessAndOneFailure(
                results,
                EmailAlreadyExistsException.class
        );

        assertEquals(1L, countUsersByEmail(email));

        Long userId = findUserId(email);

        assertEquals(1L, countUserTokens(userId));

        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that concurrent registration also respects email normalization.
    @Test
    void shouldPreventConcurrentRegistrationWithDifferentEmailCase()
            throws Exception {

        RegisterRequestDto firstRequest =
                createRegisterRequest(email);

        RegisterRequestDto secondRequest =
                createRegisterRequest(
                        email.toUpperCase(Locale.ROOT)
                );

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> authService.register(firstRequest),
                        () -> authService.register(secondRequest)
                );

        assertOneSuccessAndOneFailure(
                results,
                EmailAlreadyExistsException.class
        );

        assertEquals(1L, countUsersByEmail(email));

        assertEquals(
                0L,
                countUsersByEmail(
                        email.toUpperCase(Locale.ROOT)
                )
        );

        assertEquals(
                1L,
                countUserTokens(findUserId(email))
        );
    }

    // Verifies that different users can register concurrently.
    @Test
    void shouldAllowConcurrentRegistrationOfDifferentUsers()
            throws Exception {

        String otherEmail = generateEmail();

        RegisterRequestDto firstRequest =
                createRegisterRequest(email);

        RegisterRequestDto secondRequest =
                createRegisterRequest(otherEmail);

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> authService.register(firstRequest),
                        () -> authService.register(secondRequest)
                );

        assertAllSuccessful(results);

        Long firstUserId = findUserId(email);

        Long secondUserId = findUserId(otherEmail);

        assertNotEquals(firstUserId, secondUserId);

        assertEquals(1L, countUsersByEmail(email));

        assertEquals(1L, countUsersByEmail(otherEmail));

        assertEquals(1L, countActiveUserTokens(firstUserId));

        assertEquals(1L, countActiveUserTokens(secondUserId));
    }

    // Verifies that simultaneous logins create independent sessions.
    @Test
    void shouldCreateIndependentSessionsDuringConcurrentLogin()
            throws Exception {

        AuthResponseDto registration = registerUser(email);

        Long userId = registration.user().id();

        LoginRequestDto request =
                new LoginRequestDto(email, PASSWORD);

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> authService.login(request),
                        () -> authService.login(request)
                );

        assertAllSuccessful(results);

        AuthResponseDto firstLogin =
                results.get(0).value();

        AuthResponseDto secondLogin =
                results.get(1).value();

        assertNotEquals(
                firstLogin.refreshToken(),
                secondLogin.refreshToken()
        );

        assertNotEquals(
                firstLogin.accessToken(),
                secondLogin.accessToken()
        );

        assertEquals(
                userId,
                firstLogin.user().id()
        );

        assertEquals(
                userId,
                secondLogin.user().id()
        );

        assertEquals(3L, countUserTokens(userId));

        assertEquals(3L, countActiveUserTokens(userId));

        assertEquals(3L, countUserFamilies(userId));
    }

    // Verifies that concurrent refresh cannot rotate the same token twice.
    @Test
    void shouldPreventConcurrentRotationOfSameToken()
            throws Exception {

        AuthResponseDto registration = registerUser(email);

        Long userId = registration.user().id();

        String originalToken = registration.refreshToken();

        RefreshTokenRequestDto request =
                new RefreshTokenRequestDto(originalToken);

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> authService.refresh(request),
                        () -> authService.refresh(request)
                );

        assertOneSuccessAndOneFailure(
                results,
                RefreshTokenException.class
        );

        AuthResponseDto successfulRefresh =
                findSuccessfulResult(results);

        assertNotEquals(
                originalToken,
                successfulRefresh.refreshToken()
        );

        assertEquals(2L, countUserTokens(userId));

        assertEquals(1L, countUserFamilies(userId));

        assertEquals(0L, countActiveUserTokens(userId));

        assertEquals(0L, countNonRevokedUserTokens(userId));

        assertTrue(isTokenRevoked(originalToken));

        assertTrue(
                isTokenRevoked(
                        successfulRefresh.refreshToken()
                )
        );

        assertInvalidRefresh(
                successfulRefresh.refreshToken()
        );
    }

    // Verifies that concurrent reuse detection preserves independent sessions.
    @Test
    void shouldPreserveIndependentSessionDuringConcurrentReuse()
            throws Exception {

        AuthResponseDto registration = registerUser(email);

        Long userId = registration.user().id();

        AuthResponseDto independentSession =
                loginUser(email);

        String originalToken = registration.refreshToken();

        RefreshTokenRequestDto request =
                new RefreshTokenRequestDto(originalToken);

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> authService.refresh(request),
                        () -> authService.refresh(request)
                );

        assertOneSuccessAndOneFailure(
                results,
                RefreshTokenException.class
        );

        AuthResponseDto successfulRefresh =
                findSuccessfulResult(results);

        assertTrue(
                isTokenRevoked(
                        successfulRefresh.refreshToken()
                )
        );

        assertFalse(
                isTokenRevoked(
                        independentSession.refreshToken()
                )
        );

        assertEquals(3L, countUserTokens(userId));

        assertEquals(2L, countUserFamilies(userId));

        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that independent sessions can refresh concurrently.
    @Test
    void shouldAllowConcurrentRefreshOfIndependentSessions()
            throws Exception {

        AuthResponseDto registration = registerUser(email);

        AuthResponseDto login = loginUser(email);

        Long userId = registration.user().id();

        String firstToken = registration.refreshToken();

        String secondToken = login.refreshToken();

        UUID firstFamily = findTokenFamily(firstToken);

        UUID secondFamily = findTokenFamily(secondToken);

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> refresh(firstToken),
                        () -> refresh(secondToken)
                );

        assertAllSuccessful(results);

        String firstReplacement =
                results.get(0).value().refreshToken();

        String secondReplacement =
                results.get(1).value().refreshToken();

        assertTrue(isTokenRevoked(firstToken));

        assertTrue(isTokenRevoked(secondToken));

        assertFalse(isTokenRevoked(firstReplacement));

        assertFalse(isTokenRevoked(secondReplacement));

        assertEquals(
                firstFamily,
                findTokenFamily(firstReplacement)
        );

        assertEquals(
                secondFamily,
                findTokenFamily(secondReplacement)
        );

        assertEquals(4L, countUserTokens(userId));

        assertEquals(2L, countActiveUserTokens(userId));

        assertEquals(2L, countUserFamilies(userId));
    }

    // Verifies that different users can refresh their sessions concurrently.
    @Test
    void shouldAllowConcurrentRefreshForDifferentUsers()
            throws Exception {

        String otherEmail = generateEmail();

        AuthResponseDto firstRegistration =
                registerUser(email);

        AuthResponseDto secondRegistration =
                registerUser(otherEmail);

        Long firstUserId =
                firstRegistration.user().id();

        Long secondUserId =
                secondRegistration.user().id();

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> refresh(
                                firstRegistration.refreshToken()
                        ),
                        () -> refresh(
                                secondRegistration.refreshToken()
                        )
                );

        assertAllSuccessful(results);

        assertEquals(
                firstUserId,
                results.get(0).value().user().id()
        );

        assertEquals(
                secondUserId,
                results.get(1).value().user().id()
        );

        assertEquals(2L, countUserTokens(firstUserId));

        assertEquals(2L, countUserTokens(secondUserId));

        assertEquals(1L, countActiveUserTokens(firstUserId));

        assertEquals(1L, countActiveUserTokens(secondUserId));
    }

    // Verifies that concurrent logout and refresh leave no active session.
    @Test
    void shouldSafelyHandleConcurrentRefreshAndLogout()
            throws Exception {

        AuthResponseDto registration = registerUser(email);

        Long userId = registration.user().id();

        String originalToken = registration.refreshToken();

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> refresh(originalToken),
                        () -> {

                            logout(originalToken);

                            return null;
                        }
                );

        OperationResult<AuthResponseDto> refreshResult =
                results.get(0);

        OperationResult<AuthResponseDto> logoutResult =
                results.get(1);

        assertTrue(
                logoutResult.isSuccessful(),
                "Logout must complete successfully"
        );

        if (refreshResult.isSuccessful()) {

            String replacementToken =
                    refreshResult.value().refreshToken();

            assertTrue(
                    isTokenRevoked(replacementToken)
            );

            assertEquals(2L, countUserTokens(userId));

        } else {

            assertInstanceOf(
                    RefreshTokenException.class,
                    refreshResult.failure()
            );

            assertEquals(1L, countUserTokens(userId));
        }

        assertTrue(isTokenRevoked(originalToken));

        assertEquals(0L, countActiveUserTokens(userId));

        assertEquals(0L, countNonRevokedUserTokens(userId));

        assertInvalidRefresh(originalToken);
    }

    // Verifies that simultaneous logout requests are idempotent.
    @Test
    void shouldSafelyHandleConcurrentLogout()
            throws Exception {

        AuthResponseDto registration = registerUser(email);

        Long userId = registration.user().id();

        String rawToken = registration.refreshToken();

        List<OperationResult<Boolean>> results =
                executeConcurrently(
                        () -> {

                            logout(rawToken);

                            return true;
                        },
                        () -> {

                            logout(rawToken);

                            return true;
                        }
                );

        assertAllSuccessful(results);

        assertTrue(isTokenRevoked(rawToken));

        assertEquals(1L, countUserTokens(userId));

        assertEquals(0L, countActiveUserTokens(userId));
    }

    // Verifies that user-wide revocation safely interacts with token rotation.
    @Test
    void shouldSafelyHandleConcurrentRefreshAndUserWideRevocation()
            throws Exception {

        AuthResponseDto registration = registerUser(email);

        AuthResponseDto independentSession =
                loginUser(email);

        Long userId = registration.user().id();

        String originalToken = registration.refreshToken();

        List<OperationResult<AuthResponseDto>> results =
                executeConcurrently(
                        () -> refresh(originalToken),
                        () -> {

                            refreshTokenService
                                    .revokeAllUserTokens(userId);

                            return null;
                        }
                );

        OperationResult<AuthResponseDto> refreshResult =
                results.get(0);

        assertTrue(
                results.get(1).isSuccessful(),
                "User-wide revocation must succeed"
        );

        if (refreshResult.isSuccessful()) {

            assertTrue(
                    isTokenRevoked(
                            refreshResult.value().refreshToken()
                    )
            );

            assertEquals(3L, countUserTokens(userId));

        } else {

            assertInstanceOf(
                    RefreshTokenException.class,
                    refreshResult.failure()
            );

            assertEquals(2L, countUserTokens(userId));
        }

        assertTrue(isTokenRevoked(originalToken));

        assertTrue(
                isTokenRevoked(
                        independentSession.refreshToken()
                )
        );

        assertEquals(0L, countActiveUserTokens(userId));

        assertEquals(0L, countNonRevokedUserTokens(userId));
    }

    // Verifies that registration rolls back when its enclosing transaction fails.
    @Test
    void shouldRollbackRegistrationAndSessionOnTransactionFailure() {

        RegisterRequestDto request =
                createRegisterRequest(email);

        assertThrows(
                IllegalStateException.class,
                () -> transactionTemplate.executeWithoutResult(
                        transactionStatus -> {

                            AuthResponseDto registration =
                                    authService.register(request);

                            Long userId =
                                    registration.user().id();

                            assertEquals(
                                    1L,
                                    countUsersByEmail(email)
                            );

                            assertEquals(
                                    1L,
                                    countUserTokens(userId)
                            );

                            throw new IllegalStateException(
                                    "Simulated transaction failure"
                            );
                        }
                )
        );

        assertEquals(0L, countUsersByEmail(email));

        assertTrue(
                userRepository.findByEmail(email).isEmpty()
        );

        assertEquals(
                0L,
                countTokensByEmail(email)
        );
    }

    // Verifies that a rolled-back registration does not prevent future registration.
    @Test
    void shouldAllowRegistrationAfterTransactionRollback() {

        RegisterRequestDto request =
                createRegisterRequest(email);

        transactionTemplate.executeWithoutResult(
                transactionStatus -> {

                    authService.register(request);

                    transactionStatus.setRollbackOnly();
                }
        );

        assertEquals(0L, countUsersByEmail(email));

        AuthResponseDto registration =
                authService.register(request);

        Long userId = registration.user().id();

        assertEquals(1L, countUsersByEmail(email));

        assertEquals(1L, countUserTokens(userId));

        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Starts two operations together and retrieves their bounded results.
    private <T> List<OperationResult<T>> executeConcurrently(
            Callable<T> firstOperation,
            Callable<T> secondOperation) throws Exception {

        CountDownLatch readyLatch =
                new CountDownLatch(2);

        CountDownLatch startLatch =
                new CountDownLatch(1);

        Future<OperationResult<T>> firstFuture =
                executorService.submit(
                        () -> executeOperation(
                                firstOperation,
                                readyLatch,
                                startLatch
                        )
                );

        Future<OperationResult<T>> secondFuture =
                executorService.submit(
                        () -> executeOperation(
                                secondOperation,
                                readyLatch,
                                startLatch
                        )
                );

        try {

            assertTrue(
                    readyLatch.await(
                            TIMEOUT_SECONDS,
                            TimeUnit.SECONDS
                    ),
                    "Concurrent workers were not ready"
            );

            startLatch.countDown();

            OperationResult<T> firstResult =
                    firstFuture.get(
                            TIMEOUT_SECONDS,
                            TimeUnit.SECONDS
                    );

            OperationResult<T> secondResult =
                    secondFuture.get(
                            TIMEOUT_SECONDS,
                            TimeUnit.SECONDS
                    );

            return List.of(
                    firstResult,
                    secondResult
            );

        } finally {

            startLatch.countDown();

            if (!firstFuture.isDone()) {
                firstFuture.cancel(true);
            }

            if (!secondFuture.isDone()) {
                secondFuture.cancel(true);
            }
        }
    }

    // Executes an operation after both concurrent workers are ready.
    private <T> OperationResult<T> executeOperation(
            Callable<T> operation,
            CountDownLatch readyLatch,
            CountDownLatch startLatch) throws Exception {

        readyLatch.countDown();

        if (!startLatch.await(
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        )) {

            throw new IllegalStateException(
                    "Concurrent operation did not start"
            );
        }

        try {

            return new OperationResult<>(
                    operation.call(),
                    null
            );

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw exception;

        } catch (Exception exception) {

            return new OperationResult<>(
                    null,
                    exception
            );
        }
    }

    // Verifies that both concurrent operations completed successfully.
    private <T> void assertAllSuccessful(
            List<OperationResult<T>> results) {

        assertEquals(2, results.size());

        for (OperationResult<T> result : results) {

            assertNull(
                    result.failure(),
                    "Concurrent operation failed"
            );
        }
    }

    // Verifies that exactly one operation succeeds and one fails as expected.
    private <T> void assertOneSuccessAndOneFailure(
            List<OperationResult<T>> results,
            Class<? extends Throwable> expectedException) {

        long successfulOperations = results.stream()
                .filter(OperationResult::isSuccessful)
                .count();

        List<OperationResult<T>> failedOperations =
                results.stream()
                        .filter(result -> !result.isSuccessful())
                        .toList();

        assertEquals(1L, successfulOperations);

        assertEquals(1, failedOperations.size());

        assertInstanceOf(
                expectedException,
                failedOperations.getFirst().failure()
        );
    }

    // Retrieves the successful response from concurrent operations.
    private <T> T findSuccessfulResult(
            List<OperationResult<T>> results) {

        return results.stream()
                .filter(OperationResult::isSuccessful)
                .findFirst()
                .orElseThrow()
                .value();
    }

    // Creates and tracks a unique test account email.
    private String generateEmail() {

        String testEmail = "auth-concurrency-"
                + UUID.randomUUID()
                + "@example.com";

        testEmails.add(testEmail);

        return testEmail;
    }

    // Creates a valid registration request.
    private RegisterRequestDto createRegisterRequest(
            String userEmail) {

        return new RegisterRequestDto(
                USER_NAME,
                userEmail,
                PASSWORD
        );
    }

    // Registers a test account using the real authentication service.
    private AuthResponseDto registerUser(String userEmail) {

        return authService.register(
                createRegisterRequest(userEmail)
        );
    }

    // Creates an independent authenticated session.
    private AuthResponseDto loginUser(String userEmail) {

        return authService.login(
                new LoginRequestDto(
                        userEmail,
                        PASSWORD
                )
        );
    }

    // Rotates a refresh token through the real authentication service.
    private AuthResponseDto refresh(String rawToken) {

        return authService.refresh(
                new RefreshTokenRequestDto(rawToken)
        );
    }

    // Revokes the session associated with a refresh token.
    private void logout(String rawToken) {

        authService.logout(
                new RefreshTokenRequestDto(rawToken)
        );
    }

    // Verifies that an invalid token cannot create another session.
    private void assertInvalidRefresh(String rawToken) {

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> refresh(rawToken)
        );

        assertEquals(
                INVALID_TOKEN_MESSAGE,
                exception.getMessage()
        );
    }

    // Retrieves the persisted user ID for a test account.
    private Long findUserId(String userEmail) {

        return userRepository.findByEmail(userEmail)
                .orElseThrow()
                .getId();
    }

    // Counts persisted accounts matching an email address.
    private long countUsersByEmail(String userEmail) {

        return count("""
                SELECT COUNT(*)
                FROM users
                WHERE email = ?
                """, userEmail);
    }

    // Counts all persisted refresh tokens belonging to a user.
    private long countUserTokens(Long userId) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE user_id = ?
                """, userId);
    }

    // Counts active and unexpired refresh tokens belonging to a user.
    private long countActiveUserTokens(Long userId) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE user_id = ?
                  AND revoked_at IS NULL
                  AND expires_at > CURRENT_TIMESTAMP
                """, userId);
    }

    // Counts non-revoked refresh tokens including expired tokens.
    private long countNonRevokedUserTokens(Long userId) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE user_id = ?
                  AND revoked_at IS NULL
                """, userId);
    }

    // Counts independent session families belonging to a user.
    private long countUserFamilies(Long userId) {

        return count("""
                SELECT COUNT(DISTINCT family_id)
                FROM refresh_tokens
                WHERE user_id = ?
                """, userId);
    }

    // Counts refresh tokens associated with an account email.
    private long countTokensByEmail(String userEmail) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens token
                JOIN users account
                    ON token.user_id = account.id
                WHERE account.email = ?
                """, userEmail);
    }

    // Retrieves the session family associated with a refresh token.
    private UUID findTokenFamily(String rawToken) {

        return jdbcTemplate.queryForObject("""
                SELECT family_id
                FROM refresh_tokens
                WHERE token_hash = ?
                """,
                UUID.class,
                calculateHash(rawToken)
        );
    }

    // Checks whether a persisted refresh token has been revoked.
    private boolean isTokenRevoked(String rawToken) {

        Boolean revoked = jdbcTemplate.queryForObject("""
                SELECT revoked_at IS NOT NULL
                FROM refresh_tokens
                WHERE token_hash = ?
                """,
                Boolean.class,
                calculateHash(rawToken)
        );

        return Boolean.TRUE.equals(revoked);
    }

    // Executes a database count query.
    private long count(String sql, Object... arguments) {

        Long result = jdbcTemplate.queryForObject(
                sql,
                Long.class,
                arguments
        );

        return result == null ? 0L : result;
    }

    // Calculates the SHA-256 hash used to identify stored tokens.
    private String calculateHash(String rawToken) {

        try {

            byte[] hash = MessageDigest
                    .getInstance("SHA-256")
                    .digest(
                            rawToken.getBytes(
                                    StandardCharsets.UTF_8
                            )
                    );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                    "Unable to calculate test token hash",
                    exception
            );
        }
    }

    // Verifies that test operations use the dedicated test database.
    private void assertTestDatabase() {

        String database = jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
        );

        assertEquals(
                TEST_DATABASE,
                database,
                "Concurrency tests must use mindshelf_test"
        );
    }

    // Represents the outcome of a concurrent authentication operation.
    private record OperationResult<T>(
            T value,
            Throwable failure
    ) {

        // Checks whether the operation completed without an exception.
        boolean isSuccessful() {

            return failure == null;
        }

        // Prevents authentication responses from appearing in logs.
        @Override
        public String toString() {

            return "OperationResult[REDACTED]";
        }
    }
}