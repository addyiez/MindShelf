package com.mindshelf.capture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WebpageContentExtractorTest {

    private WebpageContentExtractor webpageContentExtractor;

    @BeforeEach
    void setUp() {
        webpageContentExtractor = new WebpageContentExtractor();
    }

    @Test
    void shouldRejectUnsupportedProtocol() {
        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract("file:///etc/passwd")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals(
                "Only HTTP and HTTPS URLs are supported",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectLocalhostUrl() {
        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract("http://localhost:8080")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals(
                "Local network URLs are not allowed",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectInvalidUrl() {
        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract("https://")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Invalid webpage URL", exception.getMessage());
    }

    @Test
    void shouldRejectPrivateIpAddress() {
        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract("http://192.168.1.1")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals(
                "Private or reserved network addresses are not allowed",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectLoopbackIpAddress() {
        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract("http://127.0.0.1")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
    }

    @Test
    void shouldRejectEmptyUrl() {
        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract("")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Webpage URL is required", exception.getMessage());
    }

    @Test
    void shouldRejectNullUrl() {
        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract(null)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Webpage URL is required", exception.getMessage());
    }

    @Test
    void shouldRejectUrlWithCredentials() {
        WebpageExtractionException exception = assertThrows(
                WebpageExtractionException.class,
                () -> webpageContentExtractor.extract(
                        "https://user:password@example.com"
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("Invalid webpage URL", exception.getMessage());
    }
}
