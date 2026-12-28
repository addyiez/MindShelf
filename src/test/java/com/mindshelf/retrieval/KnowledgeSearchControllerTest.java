package com.mindshelf.retrieval;

import com.mindshelf.auth.AuthenticatedUserProvider;
import com.mindshelf.auth.config.SecurityConfig;
import com.mindshelf.auth.config.SecurityErrorHandler;
import com.mindshelf.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Verifies authenticated semantic search and request validation.
@WebMvcTest(KnowledgeSearchController.class)
@ActiveProfiles("test")
@Import({
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        SecurityErrorHandler.class,
        AuthenticatedUserProvider.class
})
class KnowledgeSearchControllerTest {

    private static final String SEARCH_URL = "/api/v1/search";

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KnowledgeSearchService knowledgeSearchService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    // Verifies that matching knowledge items are returned.
    @Test
    void shouldReturnMatchingKnowledgeItems() throws Exception {

        KnowledgeSearchResponseDto response =
                new KnowledgeSearchResponseDto(
                        1L,
                        "Spring Boot Guide",
                        "https://spring.io",
                        "Spring Boot simplifies Java development.",
                        0.95
                );

        when(knowledgeSearchService.search(
                eq(USER_ID),
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(List.of(response));

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Java development",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId").value(1))
                .andExpect(jsonPath("$[0].title")
                        .value("Spring Boot Guide"))
                .andExpect(jsonPath("$[0].sourceUrl")
                        .value("https://spring.io"))
                .andExpect(jsonPath("$[0].matchedContent")
                        .value("Spring Boot simplifies Java development."))
                .andExpect(jsonPath("$[0].similarityScore")
                        .value(0.95));

        verify(knowledgeSearchService).search(
                USER_ID,
                new KnowledgeSearchRequestDto(
                        "Java development",
                        5
                )
        );
    }

    // Verifies that omitted topK defaults to five.
    @Test
    void shouldUseDefaultTopKWhenNotProvided() throws Exception {

        when(knowledgeSearchService.search(
                eq(USER_ID),
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(List.of());

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Redis caching"
                                }
                                """))
                .andExpect(status().isOk());

        ArgumentCaptor<KnowledgeSearchRequestDto> captor =
                ArgumentCaptor.forClass(
                        KnowledgeSearchRequestDto.class
                );

        verify(knowledgeSearchService).search(
                eq(USER_ID),
                captor.capture()
        );

        KnowledgeSearchRequestDto request = captor.getValue();

        assertEquals("Redis caching", request.query());

        assertEquals(5, request.topK());
    }

    // Verifies that unmatched queries return an empty list.
    @Test
    void shouldReturnEmptyListWhenNoMatchesAreFound() throws Exception {

        when(knowledgeSearchService.search(
                eq(USER_ID),
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(List.of());

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Unknown topic",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));

        verify(knowledgeSearchService).search(
                USER_ID,
                new KnowledgeSearchRequestDto(
                        "Unknown topic",
                        5
                )
        );
    }

    // Verifies that empty search queries are rejected.
    @Test
    void shouldRejectEmptyQuery() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(knowledgeSearchService);
    }

    // Verifies that whitespace-only search queries are rejected.
    @Test
    void shouldRejectBlankQuery() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "   ",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(knowledgeSearchService);
    }

    // Verifies that requests without a query are rejected.
    @Test
    void shouldRejectMissingQuery() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(knowledgeSearchService);
    }

    // Verifies that oversized search queries are rejected.
    @Test
    void shouldRejectQueryExceedingMaximumLength() throws Exception {

        String longQuery = "a".repeat(1001);

        String requestBody = """
                {
                    "query": "%s",
                    "topK": 5
                }
                """.formatted(longQuery);

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(knowledgeSearchService);
    }

    // Verifies that topK values below the minimum are rejected.
    @Test
    void shouldRejectTopKBelowMinimum() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Spring Boot",
                                    "topK": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(knowledgeSearchService);
    }

    // Verifies that topK values above the maximum are rejected.
    @Test
    void shouldRejectTopKAboveMaximum() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Spring Boot",
                                    "topK": 21
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(knowledgeSearchService);
    }

    // Verifies that the maximum supported topK is accepted.
    @Test
    void shouldAcceptMaximumValidTopK() throws Exception {

        when(knowledgeSearchService.search(
                eq(USER_ID),
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(List.of());

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Spring Boot",
                                    "topK": 20
                                }
                                """))
                .andExpect(status().isOk());

        verify(knowledgeSearchService).search(
                USER_ID,
                new KnowledgeSearchRequestDto(
                        "Spring Boot",
                        20
                )
        );
    }

    // Verifies that unauthenticated search requests are rejected.
    @Test
    void shouldRejectUnauthenticatedSearchRequest() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Spring Boot",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "WWW-Authenticate",
                        "Bearer"
                ))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value(
                        "Authentication is required or the access token is invalid"
                ))
                .andExpect(jsonPath("$.path").value(SEARCH_URL));

        verifyNoInteractions(knowledgeSearchService);
    }

    // Verifies that the authenticated user's ID is forwarded to search.
    @Test
    void shouldSearchUsingAuthenticatedUserId() throws Exception {

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        "Spring Boot",
                        5
                );

        when(knowledgeSearchService.search(
                OTHER_USER_ID,
                request
        )).thenReturn(List.of());

        mockMvc.perform(post(SEARCH_URL)
                        .with(authenticatedUser(OTHER_USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Spring Boot",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(knowledgeSearchService).search(
                OTHER_USER_ID,
                request
        );

        verifyNoMoreInteractions(knowledgeSearchService);
    }

    // Creates an authenticated JWT principal for controller tests.
    private JwtRequestPostProcessor authenticatedUser(Long userId) {

        return jwt()
                .jwt(token -> token
                        .subject(userId.toString())
                        .claim("role", "USER"))
                .authorities(
                        new SimpleGrantedAuthority("ROLE_USER")
                );
    }
}