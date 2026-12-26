package com.mindshelf.auth.exception;

// Represents an authentication attempt with invalid credentials.
public class InvalidCredentialsException extends RuntimeException {

    // Creates a generic authentication error without exposing account details.
    public InvalidCredentialsException() {
        super("Invalid email or password");
    }
}