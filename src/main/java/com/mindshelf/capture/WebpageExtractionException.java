package com.mindshelf.capture;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class WebpageExtractionException extends RuntimeException {

    private final HttpStatus status;

    public WebpageExtractionException(
            String message,
            HttpStatus status
    ) {
        super(message);
        this.status = status;
    }

    public WebpageExtractionException(
            String message,
            HttpStatus status,
            Throwable cause
    ) {
        super(message, cause);
        this.status = status;
    }
}