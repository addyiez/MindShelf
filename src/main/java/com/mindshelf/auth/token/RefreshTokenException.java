package com.mindshelf.auth.token;

// Represents an invalid or unusable refresh token.
public class RefreshTokenException extends RuntimeException {

    // Creates an exception with a refresh token error message.
    public RefreshTokenException(String message) {
        super(message);
    }
}