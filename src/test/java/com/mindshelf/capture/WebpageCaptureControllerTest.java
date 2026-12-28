package com.mindshelf.capture;

import com.mindshelf.auth.AuthenticatedUserProvider;
import com.mindshelf.auth.User;
import com.mindshelf.auth.config.SecurityConfig;
import com.mindshelf.auth.config.SecurityErrorHandler;
import com.mindshelf.exception.GlobalExceptionHandler;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Verifies authenticated webpage capture and extraction error handling.
@WebMvcTest(WebpageCaptureController.class)
@Import({
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        SecurityErrorHandler.class,
        AuthenticatedUserProvider.class
})
@ActiveProfiles("test")
class WebpageCaptureControllerTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;
    private static final Long ITEM_ID = 10L;

    private static final String BASE_URL =
            "/api/v1/capture/webpage";

    private static final String SPRING_BOOT_URL =
            "https://spring.io/projects/spring-boot";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WebpageContentExtractor webpageContentExtractor;

    @MockitoBean
    private KnowledgeItemService knowledgeItemService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private final User owner = new User(
            "Test User",
            "owner@example.com",
            "test-password-hash"
    );

    // Creates an authenticated JWT request for the supplied user.
    private JwtRequestPostProcessor authenticatedUser(Long userId) {

        return jwt()
                .jwt(token -> token
                        .subject(userId.toString())
                        .claim("role", "USER")
                )
                .authorities(
                        new SimpleGrantedAuthority("ROLE_USER")
                );
    }

    // Creates a knowledge item from extracted webpage content.
    private KnowledgeItem createTestItem(
            User user,
            WebpageContent webpage
    ) {

        KnowledgeItem item = new KnowledgeItem(
                user,
                webpage.title(),
                webpage.url(),
                webpage.content()
        );

        item.setId(ITEM_ID);

        return item;
    }

    // Verifies that captured webpages are saved for the authenticated user.
    @Test
    void shouldCaptureWebpage() throws Exception {

        WebpageContent webpage = new WebpageContent(
                "Spring Boot",
                SPRING_BOOT_URL,
                "Spring Boot simplifies Java development."
        );

        KnowledgeItem item = createTestItem(owner, webpage);

        when(webpageContentExtractor.extract(webpage.url()))
                .thenReturn(webpage);

        when(knowledgeItemService.createKnowledgeItem(
                USER_ID,
                webpage.title(),
                webpage.url(),
                webpage.content()
        )).thenReturn(item);

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "https://spring.io/projects/spring-boot"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ITEM_ID))
                .andExpect(jsonPath("$.title").value("Spring Boot"))
                .andExpect(jsonPath("$.sourceUrl").value(webpage.url()))
                .andExpect(jsonPath("$.content").value(webpage.content()))
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        verify(webpageContentExtractor).extract(webpage.url());

        verify(knowledgeItemService).createKnowledgeItem(
                USER_ID,
                webpage.title(),
                webpage.url(),
                webpage.content()
        );
    }

    // Verifies that empty URLs are rejected before webpage extraction.
    @Test
    void shouldRejectEmptyUrl() throws Exception {

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"))
                .andExpect(jsonPath("$.validationErrors.url").exists());

        verifyNoInteractions(
                webpageContentExtractor,
                knowledgeItemService
        );
    }

    // Verifies that restricted network URLs return HTTP 400.
    @Test
    void shouldRejectRestrictedUrl() throws Exception {

        String url = "http://localhost:8080";

        when(webpageContentExtractor.extract(url))
                .thenThrow(new WebpageExtractionException(
                        "Local network URLs are not allowed",
                        HttpStatus.BAD_REQUEST
                ));

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "http://localhost:8080"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message")
                        .value("Local network URLs are not allowed"))
                .andExpect(jsonPath("$.path").value(BASE_URL));

        verify(webpageContentExtractor).extract(url);

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that unavailable webpages return HTTP 502.
    @Test
    void shouldReturnBadGatewayWhenWebpageIsUnavailable()
            throws Exception {

        String url = "https://example.com";

        when(webpageContentExtractor.extract(url))
                .thenThrow(new WebpageExtractionException(
                        "Unable to resolve webpage hostname",
                        HttpStatus.BAD_GATEWAY
                ));

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "https://example.com"
                                }
                                """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message")
                        .value("Unable to resolve webpage hostname"));

        verify(webpageContentExtractor).extract(url);

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that webpage request timeouts return HTTP 504.
    @Test
    void shouldReturnGatewayTimeoutWhenWebpageRequestTimesOut()
            throws Exception {

        String url = "https://example.com";

        when(webpageContentExtractor.extract(url))
                .thenThrow(new WebpageExtractionException(
                        "Webpage request timed out",
                        HttpStatus.GATEWAY_TIMEOUT
                ));

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "https://example.com"
                                }
                                """))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.status").value(504))
                .andExpect(jsonPath("$.message")
                        .value("Webpage request timed out"));

        verify(webpageContentExtractor).extract(url);

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that webpages without readable content return HTTP 422.
    @Test
    void shouldReturnUnprocessableContentWhenWebpageIsEmpty()
            throws Exception {

        String url = "https://example.com";

        when(webpageContentExtractor.extract(url))
                .thenThrow(new WebpageExtractionException(
                        "No readable content found on the webpage",
                        HttpStatus.UNPROCESSABLE_CONTENT
                ));

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "https://example.com"
                                }
                                """))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.message")
                        .value("No readable content found on the webpage"));

        verify(webpageContentExtractor).extract(url);

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that unauthenticated requests cannot capture webpages.
    @Test
    void shouldRejectUnauthenticatedCaptureRequest()
            throws Exception {

        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "https://spring.io/projects/spring-boot"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "WWW-Authenticate",
                        "Bearer"
                ))
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(
                webpageContentExtractor,
                knowledgeItemService
        );
    }

    // Verifies that authentication is required before request validation.
    @Test
    void shouldRejectUnauthenticatedRequestBeforeValidation()
            throws Exception {

        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": ""
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(
                webpageContentExtractor,
                knowledgeItemService
        );
    }

    // Verifies that webpage capture uses the current user's identity.
    @Test
    void shouldCaptureWebpageForAnotherAuthenticatedUser()
            throws Exception {

        User otherUser = new User(
                "Other User",
                "other@example.com",
                "test-password-hash"
        );

        WebpageContent webpage = new WebpageContent(
                "Spring Boot",
                SPRING_BOOT_URL,
                "Spring Boot simplifies Java development."
        );

        KnowledgeItem item = createTestItem(otherUser, webpage);

        when(webpageContentExtractor.extract(webpage.url()))
                .thenReturn(webpage);

        when(knowledgeItemService.createKnowledgeItem(
                OTHER_USER_ID,
                webpage.title(),
                webpage.url(),
                webpage.content()
        )).thenReturn(item);

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(OTHER_USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "https://spring.io/projects/spring-boot"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value(webpage.title()))
                .andExpect(jsonPath("$.sourceUrl").value(webpage.url()));

        verify(webpageContentExtractor).extract(webpage.url());

        verify(knowledgeItemService).createKnowledgeItem(
                OTHER_USER_ID,
                webpage.title(),
                webpage.url(),
                webpage.content()
        );

        verify(knowledgeItemService, never()).createKnowledgeItem(
                eq(USER_ID),
                anyString(),
                anyString(),
                anyString()
        );
    }
}