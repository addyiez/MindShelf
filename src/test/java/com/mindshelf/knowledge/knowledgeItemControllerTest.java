package com.mindshelf.knowledge;

import com.mindshelf.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(KnowledgeItemController.class)
@Import(GlobalExceptionHandler.class)
@ActiveProfiles("test")
class KnowledgeItemControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private KnowledgeItemService knowledgeItemService;

    @Test
    void shouldCreateKnowledgeItem() throws Exception {
        KnowledgeItem item = new KnowledgeItem(
                "Spring Boot Guide",
                "https://example.com",
                "Spring Boot learning material"
        );

        when(knowledgeItemService.createKnowledgeItem(
                eq("Spring Boot Guide"),
                eq("https://example.com"),
                eq("Spring Boot learning material")
        )).thenReturn(item);

        mockMvc.perform(post("/api/v1/knowledge-items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Spring Boot Guide",
                                    "sourceUrl": "https://example.com",
                                    "content": "Spring Boot learning material"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Spring Boot Guide"))
                .andExpect(jsonPath("$.sourceUrl").value("https://example.com"));

        verify(knowledgeItemService).createKnowledgeItem(
                "Spring Boot Guide",
                "https://example.com",
                "Spring Boot learning material"
        );
    }

    @Test
    void shouldReturnAllKnowledgeItems() throws Exception {
        KnowledgeItem firstItem = new KnowledgeItem(
                "Java Basics",
                null,
                "Java learning material"
        );

        KnowledgeItem secondItem = new KnowledgeItem(
                "Spring Boot",
                null,
                "Spring Boot learning material"
        );

        when(knowledgeItemService.getAllKnowledgeItems())
                .thenReturn(List.of(firstItem, secondItem));

        mockMvc.perform(get("/api/v1/knowledge-items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].title").value("Java Basics"))
                .andExpect(jsonPath("$[1].title").value("Spring Boot"));

        verify(knowledgeItemService).getAllKnowledgeItems();
    }

    @Test
    void shouldReturnKnowledgeItemById() throws Exception {
        KnowledgeItem item = new KnowledgeItem(
                "Java Basics",
                null,
                "Java learning material"
        );

        when(knowledgeItemService.getKnowledgeItemById(1L))
                .thenReturn(item);

        mockMvc.perform(get("/api/v1/knowledge-items/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Java Basics"));

        verify(knowledgeItemService).getKnowledgeItemById(1L);
    }

    @Test
    void shouldUpdateKnowledgeItem() throws Exception {
        KnowledgeItem item = new KnowledgeItem(
                "Updated Java Guide",
                "https://example.com/updated",
                "Updated Java learning material"
        );

        when(knowledgeItemService.updateKnowledgeItem(
                eq(1L),
                eq("Updated Java Guide"),
                eq("https://example.com/updated"),
                eq("Updated Java learning material")
        )).thenReturn(item);

        mockMvc.perform(put("/api/v1/knowledge-items/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Updated Java Guide",
                                    "sourceUrl": "https://example.com/updated",
                                    "content": "Updated Java learning material"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated Java Guide"))
                .andExpect(jsonPath("$.sourceUrl")
                        .value("https://example.com/updated"));

        verify(knowledgeItemService).updateKnowledgeItem(
                1L,
                "Updated Java Guide",
                "https://example.com/updated",
                "Updated Java learning material"
        );
    }

    @Test
    void shouldDeleteKnowledgeItem() throws Exception {
        doNothing().when(knowledgeItemService).deleteKnowledgeItem(1L);

        mockMvc.perform(delete("/api/v1/knowledge-items/1"))
                .andExpect(status().isNoContent());

        verify(knowledgeItemService).deleteKnowledgeItem(1L);
    }

    @Test
    void shouldReturnBadRequestWhenRequestValidationFails() throws Exception {
        mockMvc.perform(post("/api/v1/knowledge-items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "",
                                    "sourceUrl": null,
                                    "content": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"))
                .andExpect(jsonPath("$.validationErrors.title").exists())
                .andExpect(jsonPath("$.validationErrors.content").exists());

        verifyNoInteractions(knowledgeItemService);
    }

    @Test
    void shouldReturnNotFoundWhenKnowledgeItemDoesNotExist() throws Exception {
        when(knowledgeItemService.getKnowledgeItemById(99L))
                .thenThrow(new KnowledgeItemNotFoundException(99L));

        mockMvc.perform(get("/api/v1/knowledge-items/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Knowledge item not found with ID: 99"));

        verify(knowledgeItemService).getKnowledgeItemById(99L);
    }
}
