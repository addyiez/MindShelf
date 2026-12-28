package com.mindshelf.rag;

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

// Verifies authenticated RAG requests, validation and error handling.
@WebMvcTest(RagController.class)
@ActiveProfiles("test")
@Import({
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        SecurityErrorHandler.class,
        AuthenticatedUserProvider.class
})
class RagControllerTest {

    private static final String ASK_ENDPOINT = "/api/v1/ask";

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RagService ragService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    // Verifies that valid questions return answers with source metadata.
    @Test
    void shouldReturnAnswerWithSources() throws Exception {

        RagSourceDto source = new RagSourceDto(
                24L,
                "PostgreSQL and pgvector",
                "https://github.com/pgvector/pgvector",
                0.85
        );

        RagResponseDto response = new RagResponseDto(
                "What is pgvector?",
                "pgvector supports vector similarity search.",
                true,
                List.of(source)
        );

        when(ragService.ask(
                eq(USER_ID),
                any(RagRequestDto.class)
        )).thenReturn(response);

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is pgvector?",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.question")
                        .value("What is pgvector?"))
                .andExpect(jsonPath("$.answer")
                        .value("pgvector supports vector similarity search."))
                .andExpect(jsonPath("$.contextFound").value(true))
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(24))
                .andExpect(jsonPath("$.sources[0].title")
                        .value("PostgreSQL and pgvector"))
                .andExpect(jsonPath("$.sources[0].sourceUrl")
                        .value("https://github.com/pgvector/pgvector"))
                .andExpect(jsonPath("$.sources[0].similarityScore")
                        .value(0.85));

        verify(ragService).ask(
                USER_ID,
                new RagRequestDto("What is pgvector?", 5)
        );
    }

    // Verifies that questions without context return a fallback response.
    @Test
    void shouldReturnFallbackResponseWithoutSources() throws Exception {

        when(ragService.ask(
                eq(USER_ID),
                any(RagRequestDto.class)
        )).thenReturn(new RagResponseDto(
                "How do I bake a cake?",
                "I couldn't find relevant information in your saved "
                        + "knowledge to answer this question.",
                false,
                List.of()
        ));

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "How do I bake a cake?",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contextFound").value(false))
                .andExpect(jsonPath("$.sources").isEmpty())
                .andExpect(jsonPath("$.answer").value(
                        "I couldn't find relevant information in your saved "
                                + "knowledge to answer this question."
                ));

        verify(ragService).ask(
                USER_ID,
                new RagRequestDto("How do I bake a cake?", 5)
        );
    }

    // Verifies that omitted topK defaults to five.
    @Test
    void shouldUseDefaultTopKWhenOmitted() throws Exception {

        when(ragService.ask(
                eq(USER_ID),
                any(RagRequestDto.class)
        )).thenReturn(new RagResponseDto(
                "What is Spring Boot?",
                "Spring Boot simplifies Java development.",
                true,
                List.of(new RagSourceDto(
                        16L,
                        "Spring Boot",
                        "https://spring.io",
                        0.90
                ))
        ));

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is Spring Boot?"
                                }
                                """))
                .andExpect(status().isOk());

        ArgumentCaptor<RagRequestDto> captor =
                ArgumentCaptor.forClass(RagRequestDto.class);

        verify(ragService).ask(
                eq(USER_ID),
                captor.capture()
        );

        assertEquals(
                "What is Spring Boot?",
                captor.getValue().question()
        );

        assertEquals(5, captor.getValue().topK());
    }

    // Verifies that empty questions return a validation error.
    @Test
    void shouldRejectEmptyQuestion() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(ragService);
    }

    // Verifies that whitespace-only questions are rejected.
    @Test
    void shouldRejectBlankQuestion() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "   ",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(ragService);
    }

    // Verifies that requests without a question are rejected.
    @Test
    void shouldRejectMissingQuestion() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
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

        verifyNoInteractions(ragService);
    }

    // Verifies that oversized questions are rejected.
    @Test
    void shouldRejectOversizedQuestion() throws Exception {

        String requestBody = """
                {
                    "question": "%s",
                    "topK": 5
                }
                """.formatted("A".repeat(1001));

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(ragService);
    }

    // Verifies that topK values below the minimum are rejected.
    @Test
    void shouldRejectTopKBelowMinimum() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is Spring Boot?",
                                    "topK": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(ragService);
    }

    // Verifies that topK values above the maximum are rejected.
    @Test
    void shouldRejectTopKAboveMaximum() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is Spring Boot?",
                                    "topK": 11
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(ragService);
    }

    // Verifies that AI generation failures return a gateway error.
    @Test
    void shouldReturnBadGatewayWhenGenerationFails() throws Exception {

        when(ragService.ask(
                eq(USER_ID),
                any(RagRequestDto.class)
        )).thenThrow(new RagGenerationException(
                "Unable to generate an answer at the moment"
        ));

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is pgvector?",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message")
                        .value("Unable to generate an answer at the moment"))
                .andExpect(jsonPath("$.path").value(ASK_ENDPOINT));

        verify(ragService).ask(
                USER_ID,
                new RagRequestDto("What is pgvector?", 5)
        );
    }

    // Verifies that unauthenticated RAG requests are rejected.
    @Test
    void shouldRejectUnauthenticatedRagRequest() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is pgvector?",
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
                .andExpect(jsonPath("$.path").value(ASK_ENDPOINT));

        verifyNoInteractions(ragService);
    }

    // Verifies that RAG receives the authenticated user's identifier.
    @Test
    void shouldGenerateAnswerUsingAuthenticatedUserId() throws Exception {

        RagRequestDto request =
                new RagRequestDto("What is pgvector?", 5);

        when(ragService.ask(
                OTHER_USER_ID,
                request
        )).thenReturn(new RagResponseDto(
                "What is pgvector?",
                "I couldn't find relevant information in your saved "
                        + "knowledge to answer this question.",
                false,
                List.of()
        ));

        mockMvc.perform(post(ASK_ENDPOINT)
                        .with(authenticatedUser(OTHER_USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is pgvector?",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contextFound").value(false))
                .andExpect(jsonPath("$.sources").isEmpty());

        verify(ragService).ask(
                OTHER_USER_ID,
                request
        );

        verifyNoMoreInteractions(ragService);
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