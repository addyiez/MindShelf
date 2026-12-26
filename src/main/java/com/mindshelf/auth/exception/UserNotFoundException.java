package com.mindshelf.auth.exception;

// Represents a user account that could not be found.
public class UserNotFoundException extends RuntimeException {

    // Creates an exception for an unavailable user account.
    public UserNotFoundException() {
        super("User account not found");
    }
}