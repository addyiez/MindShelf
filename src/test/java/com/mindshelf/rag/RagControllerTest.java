package com.mindshelf.rag;

import com.mindshelf.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Tests RAG endpoint responses, validation and exception handling.
@WebMvcTest(RagController.class)
@Import(GlobalExceptionHandler.class)
@ActiveProfiles("rag-controller-test")
class RagControllerTest {

    private static final String ASK_ENDPOINT = "/api/v1/ask";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RagService ragService;

    // Verifies that valid questions return an answer with source metadata.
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

        when(ragService.ask(any(RagRequestDto.class)))
                .thenReturn(response);

        mockMvc.perform(post(ASK_ENDPOINT)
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
    }

    // Verifies that questions without relevant context return an empty source list.
    @Test
    void shouldReturnFallbackResponseWithoutSources() throws Exception {

        when(ragService.ask(any(RagRequestDto.class)))
                .thenReturn(new RagResponseDto(
                        "How do I bake a cake?",
                        "No relevant knowledge found.",
                        false,
                        List.of()
                ));

        mockMvc.perform(post(ASK_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "How do I bake a cake?",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contextFound").value(false))
                .andExpect(jsonPath("$.sources").isEmpty());
    }

    // Verifies that omitted topK defaults to five.
    @Test
    void shouldUseDefaultTopKWhenOmitted() throws Exception {

        when(ragService.ask(any(RagRequestDto.class)))
                .thenReturn(new RagResponseDto(
                        "What is Spring Boot?",
                        "Spring Boot simplifies Java development.",
                        true,
                        List.of()
                ));

        mockMvc.perform(post(ASK_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is Spring Boot?"
                                }
                                """))
                .andExpect(status().isOk());

        ArgumentCaptor<RagRequestDto> captor =
                ArgumentCaptor.forClass(RagRequestDto.class);

        verify(ragService).ask(captor.capture());

        assertEquals(5, captor.getValue().topK());
    }

    // Verifies that empty questions return a validation error.
    @Test
    void shouldRejectEmptyQuestion() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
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
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "   ",
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(ragService);
    }

    // Verifies that requests without a question are rejected.
    @Test
    void shouldRejectMissingQuestion() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "topK": 5
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(ragService);
    }

    // Verifies that questions exceeding the maximum length are rejected.
    @Test
    void shouldRejectOversizedQuestion() throws Exception {

        String requestBody = """
                {
                    "question": "%s",
                    "topK": 5
                }
                """.formatted("A".repeat(1001));

        mockMvc.perform(post(ASK_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(ragService);
    }

    // Verifies that topK values below the minimum are rejected.
    @Test
    void shouldRejectTopKBelowMinimum() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is Spring Boot?",
                                    "topK": 0
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(ragService);
    }

    // Verifies that topK values above the maximum are rejected.
    @Test
    void shouldRejectTopKAboveMaximum() throws Exception {

        mockMvc.perform(post(ASK_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "question": "What is Spring Boot?",
                                    "topK": 11
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(ragService);
    }

    // Verifies that AI generation failures return a controlled gateway error.
    @Test
    void shouldReturnBadGatewayWhenGenerationFails() throws Exception {

        when(ragService.ask(any(RagRequestDto.class)))
                .thenThrow(new RagGenerationException(
                        "Unable to generate an answer at the moment"
                ));

        mockMvc.perform(post(ASK_ENDPOINT)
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
    }
}