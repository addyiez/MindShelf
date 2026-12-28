package com.mindshelf.capture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Verifies webpage URL validation and restricted network access.
class WebpageContentExtractorTest {

    private WebpageContentExtractor webpageContentExtractor;

    // Initializes the webpage extractor before each test.
    @BeforeEach
    void setUp() {

        webpageContentExtractor = new WebpageContentExtractor();
    }

    // Verifies that unsupported URL protocols are rejected.
    @Test
    void shouldRejectUnsupportedProtocol() {

        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract(
                        "file:///etc/passwd"
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());

        assertEquals(
                "Only HTTP and HTTPS URLs are supported",
                exception.getMessage()
        );
    }

    // Verifies that localhost URLs cannot be accessed.
    @Test
    void shouldRejectLocalhostUrl() {

        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract(
                        "http://localhost:8080"
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());

        assertEquals(
                "Local network URLs are not allowed",
                exception.getMessage()
        );
    }

    // Verifies that malformed webpage URLs are rejected.
    @Test
    void shouldRejectInvalidUrl() {

        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract("https://")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());

        assertEquals(
                "Invalid webpage URL",
                exception.getMessage()
        );
    }

    // Verifies that private network IP addresses are blocked.
    @Test
    void shouldRejectPrivateIpAddress() {

        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract(
                        "http://192.168.1.1"
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());

        assertEquals(
                "Private or reserved network addresses are not allowed",
                exception.getMessage()
        );
    }

    // Verifies that loopback IP addresses cannot be accessed.
    @Test
    void shouldRejectLoopbackIpAddress() {

        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract(
                        "http://127.0.0.1"
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    // Verifies that empty webpage URLs are rejected.
    @Test
    void shouldRejectEmptyUrl() {

        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract("")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());

        assertEquals(
                "Webpage URL is required",
                exception.getMessage()
        );
    }

    // Verifies that null webpage URLs are rejected.
    @Test
    void shouldRejectNullUrl() {

        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract(null)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());

        assertEquals(
                "Webpage URL is required",
                exception.getMessage()
        );
    }

    // Verifies that URLs containing embedded credentials are rejected.
    @Test
    void shouldRejectUrlWithCredentials() {

        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract(
                        "https://user:password@example.com"
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());

        assertEquals(
                "Invalid webpage URL",
                exception.getMessage()
        );
    }
}