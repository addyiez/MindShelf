package com.mindshelf.capture;

import lombok.Getter;
import org.springframework.http.HttpStatus;

// Represents a webpage extraction failure with its corresponding HTTP status.
@Getter
public class WebpageExtractionException extends RuntimeException {

    private final HttpStatus status;

    // Creates an extraction exception with a message and HTTP status.
    public WebpageExtractionException(
            String message,
            HttpStatus status
    ) {
        super(message);
        this.status = status;
    }

    // Creates an extraction exception with its underlying cause.
    public WebpageExtractionException(
            String message,
            HttpStatus status,
            Throwable cause
    ) {
        super(message, cause);
        this.status = status;
    }
}