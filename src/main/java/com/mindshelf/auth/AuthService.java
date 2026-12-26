package com.mindshelf.auth;

import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.LoginRequestDto;
import com.mindshelf.auth.dto.RefreshTokenRequestDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.auth.dto.UserResponseDto;
import com.mindshelf.auth.exception.EmailAlreadyExistsException;
import com.mindshelf.auth.exception.InvalidCredentialsException;
import com.mindshelf.auth.exception.UserNotFoundException;
import com.mindshelf.auth.token.RefreshTokenResult;
import com.mindshelf.auth.token.RefreshTokenService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

// Coordinates user registration, authentication and session management.
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    private final String dummyPasswordHash;

    // Initializes authentication dependencies and a dummy password hash.
    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenService refreshTokenService) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;

        dummyPasswordHash = passwordEncoder.encode(
                UUID.randomUUID().toString()
        );
    }

    // Registers a new user and creates an authenticated session.
    @Transactional
    public AuthResponseDto register(RegisterRequestDto request) {

        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException();
        }

        String passwordHash = passwordEncoder.encode(
                request.password()
        );

        User user = new User(
                request.name().strip(),
                email,
                passwordHash
        );

        User savedUser;

        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {

            if (isUniqueConstraintViolation(exception)) {
                throw new EmailAlreadyExistsException();
            }

            throw exception;
        }

        RefreshTokenResult refreshToken =
                refreshTokenService.createRefreshToken(savedUser);

        return buildAuthResponse(refreshToken);
    }

    // Verifies user credentials and creates a new login session.
    public AuthResponseDto login(LoginRequestDto request) {

        String email = normalizeEmail(request.email());

        Optional<User> userOptional =
                userRepository.findByEmail(email);

        String passwordHash = userOptional
                .map(User::getPasswordHash)
                .orElse(dummyPasswordHash);

        boolean passwordMatches = passwordEncoder.matches(
                request.password(),
                passwordHash
        );

        if (userOptional.isEmpty() || !passwordMatches) {
            throw new InvalidCredentialsException();
        }

        User user = userOptional.get();

        RefreshTokenResult refreshToken =
                refreshTokenService.createRefreshToken(user);

        return buildAuthResponse(refreshToken);
    }

    // Rotates a refresh token and generates a new authentication response.
    public AuthResponseDto refresh(RefreshTokenRequestDto request) {

        RefreshTokenResult refreshToken =
                refreshTokenService.rotateRefreshToken(
                        request.refreshToken()
                );

        return buildAuthResponse(refreshToken);
    }

    // Revokes the session associated with the submitted refresh token.
    public void logout(RefreshTokenRequestDto request) {

        refreshTokenService.revokeRefreshToken(
                request.refreshToken()
        );
    }

    // Retrieves the account details of an authenticated user.
    @Transactional(readOnly = true)
    public UserResponseDto getCurrentUser(Long userId) {

        User user = userRepository.findById(userId)
                .orElseThrow(UserNotFoundException::new);

        return UserResponseDto.from(user);
    }

    // Normalizes email addresses for consistent storage and lookup.
    private String normalizeEmail(String email) {

        return email.strip().toLowerCase(Locale.ROOT);
    }

    // Builds the authentication response using newly issued tokens.
    private AuthResponseDto buildAuthResponse(
            RefreshTokenResult refreshToken) {

        User user = refreshToken.user();

        String accessToken =
                jwtService.generateAccessToken(user);

        return new AuthResponseDto(
                accessToken,
                refreshToken.token(),
                "Bearer",
                jwtService.getAccessTokenExpiration(),
                refreshToken.expiresAt(),
                UserResponseDto.from(user)
        );
    }

    // Checks whether a database error represents a unique constraint violation.
    private boolean isUniqueConstraintViolation(Throwable exception) {

        Throwable cause = exception;

        while (cause != null) {

            if (cause instanceof java.sql.SQLException sqlException
                    && "23505".equals(sqlException.getSQLState())) {

                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }
}