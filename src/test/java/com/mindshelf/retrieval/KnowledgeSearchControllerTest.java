package com.mindshelf.retrieval;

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
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(KnowledgeSearchController.class)
@ActiveProfiles("search-controller-test")
@Import(GlobalExceptionHandler.class)
class KnowledgeSearchControllerTest {

    private static final String SEARCH_URL = "/api/v1/search";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KnowledgeSearchService knowledgeSearchService;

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

        when(knowledgeSearchService.search(any()))
                .thenReturn(List.of(response));

        mockMvc.perform(post(SEARCH_URL)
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
                .andExpect(jsonPath("$[0].title").value("Spring Boot Guide"))
                .andExpect(jsonPath("$[0].sourceUrl").value("https://spring.io"))
                .andExpect(jsonPath("$[0].matchedContent")
                        .value("Spring Boot simplifies Java development."))
                .andExpect(jsonPath("$[0].similarityScore").value(0.95));

        verify(knowledgeSearchService).search(
                new KnowledgeSearchRequestDto("Java development", 5)
        );
    }

    @Test
    void shouldUseDefaultTopKWhenNotProvided() throws Exception {

        when(knowledgeSearchService.search(any()))
                .thenReturn(List.of());

        mockMvc.perform(post(SEARCH_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Redis caching"
                                }
                                """))
                .andExpect(status().isOk());

        ArgumentCaptor<KnowledgeSearchRequestDto> captor =
                ArgumentCaptor.forClass(KnowledgeSearchRequestDto.class);

        verify(knowledgeSearchService).search(captor.capture());

        KnowledgeSearchRequestDto request = captor.getValue();

        assertEquals("Redis caching", request.query());
        assertEquals(5, request.topK());
    }

    @Test
    void shouldReturnEmptyListWhenNoMatchesAreFound() throws Exception {

        when(knowledgeSearchService.search(any()))
                .thenReturn(List.of());

        mockMvc.perform(post(SEARCH_URL)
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

        verify(knowledgeSearchService).search(any());
    }

    @Test
    void shouldRejectEmptyQuery() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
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

    @Test
    void shouldRejectBlankQuery() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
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

    @Test
    void shouldRejectMissingQuery() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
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
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(knowledgeSearchService);
    }

    @Test
    void shouldRejectTopKBelowMinimum() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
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

    @Test
    void shouldRejectTopKAboveMaximum() throws Exception {

        mockMvc.perform(post(SEARCH_URL)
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

    @Test
    void shouldAcceptMaximumValidTopK() throws Exception {

        when(knowledgeSearchService.search(any()))
                .thenReturn(List.of());

        mockMvc.perform(post(SEARCH_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "query": "Spring Boot",
                                    "topK": 20
                                }
                                """))
                .andExpect(status().isOk());

        verify(knowledgeSearchService).search(
                new KnowledgeSearchRequestDto("Spring Boot", 20)
        );
    }
}