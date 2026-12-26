package com.mindshelf.auth.exception;

// Represents an attempt to register an already registered email address.
public class EmailAlreadyExistsException extends RuntimeException {

    // Creates an exception with a duplicate email error message.
    public EmailAlreadyExistsException() {
        super("An account with this email already exists");
    }
}