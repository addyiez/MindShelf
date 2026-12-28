package com.mindshelf.knowledge;

import com.mindshelf.auth.AuthenticatedUserProvider;
import com.mindshelf.auth.User;
import com.mindshelf.auth.config.SecurityConfig;
import com.mindshelf.auth.config.SecurityErrorHandler;
import com.mindshelf.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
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

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Verifies authenticated knowledge APIs and user-level access restrictions.
@WebMvcTest(KnowledgeItemController.class)
@Import({
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        SecurityErrorHandler.class,
        AuthenticatedUserProvider.class
})
@ActiveProfiles("test")
class KnowledgeItemControllerTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;
    private static final Long ITEM_ID = 10L;

    private static final String BASE_URL =
            "/api/v1/knowledge-items";

    @Autowired
    private MockMvc mockMvc;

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

    // Creates a reusable knowledge item for controller responses.
    private KnowledgeItem createTestItem(
            String title,
            String sourceUrl,
            String content
    ) {

        KnowledgeItem item = new KnowledgeItem(
                owner,
                title,
                sourceUrl,
                content
        );

        item.setId(ITEM_ID);

        return item;
    }

    // Verifies that an authenticated user can create a knowledge item.
    @Test
    void shouldCreateKnowledgeItem() throws Exception {

        KnowledgeItem item = createTestItem(
                "Spring Boot Guide",
                "https://example.com",
                "Spring Boot learning material"
        );

        when(knowledgeItemService.createKnowledgeItem(
                USER_ID,
                "Spring Boot Guide",
                "https://example.com",
                "Spring Boot learning material"
        )).thenReturn(item);

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Spring Boot Guide",
                                    "sourceUrl": "https://example.com",
                                    "content": "Spring Boot learning material"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ITEM_ID))
                .andExpect(jsonPath("$.title").value("Spring Boot Guide"))
                .andExpect(jsonPath("$.sourceUrl")
                        .value("https://example.com"))
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        verify(knowledgeItemService).createKnowledgeItem(
                USER_ID,
                "Spring Boot Guide",
                "https://example.com",
                "Spring Boot learning material"
        );
    }

    // Verifies that listing uses the authenticated user's identity.
    @Test
    void shouldReturnAllKnowledgeItems() throws Exception {

        KnowledgeItem firstItem = createTestItem(
                "Java Basics",
                null,
                "Java learning material"
        );

        KnowledgeItem secondItem = createTestItem(
                "Spring Boot",
                null,
                "Spring Boot learning material"
        );

        secondItem.setId(11L);

        when(knowledgeItemService.getAllKnowledgeItems(USER_ID))
                .thenReturn(List.of(firstItem, secondItem));

        mockMvc.perform(get(BASE_URL)
                        .with(authenticatedUser(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].title").value("Java Basics"))
                .andExpect(jsonPath("$[1].title").value("Spring Boot"));

        verify(knowledgeItemService)
                .getAllKnowledgeItems(USER_ID);
    }

    // Verifies that an authenticated user can retrieve an owned item.
    @Test
    void shouldReturnKnowledgeItemById() throws Exception {

        KnowledgeItem item = createTestItem(
                "Java Basics",
                null,
                "Java learning material"
        );

        when(knowledgeItemService.getKnowledgeItemById(
                USER_ID,
                ITEM_ID
        )).thenReturn(item);

        mockMvc.perform(get(BASE_URL + "/{id}", ITEM_ID)
                        .with(authenticatedUser(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ITEM_ID))
                .andExpect(jsonPath("$.title").value("Java Basics"));

        verify(knowledgeItemService)
                .getKnowledgeItemById(USER_ID, ITEM_ID);
    }

    // Verifies that an authenticated user can update an owned item.
    @Test
    void shouldUpdateKnowledgeItem() throws Exception {

        KnowledgeItem item = createTestItem(
                "Updated Java Guide",
                "https://example.com/updated",
                "Updated Java learning material"
        );

        when(knowledgeItemService.updateKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Updated Java Guide",
                "https://example.com/updated",
                "Updated Java learning material"
        )).thenReturn(item);

        mockMvc.perform(put(BASE_URL + "/{id}", ITEM_ID)
                        .with(authenticatedUser(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Updated Java Guide",
                                    "sourceUrl": "https://example.com/updated",
                                    "content": "Updated Java learning material"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title")
                        .value("Updated Java Guide"))
                .andExpect(jsonPath("$.sourceUrl")
                        .value("https://example.com/updated"));

        verify(knowledgeItemService).updateKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Updated Java Guide",
                "https://example.com/updated",
                "Updated Java learning material"
        );
    }

    // Verifies that an authenticated user can delete an owned item.
    @Test
    void shouldDeleteKnowledgeItem() throws Exception {

        mockMvc.perform(delete(BASE_URL + "/{id}", ITEM_ID)
                        .with(authenticatedUser(USER_ID)))
                .andExpect(status().isNoContent());

        verify(knowledgeItemService)
                .deleteKnowledgeItem(USER_ID, ITEM_ID);
    }

    // Verifies that invalid authenticated requests return validation errors.
    @Test
    void shouldReturnBadRequestWhenRequestValidationFails()
            throws Exception {

        mockMvc.perform(post(BASE_URL)
                        .with(authenticatedUser(USER_ID))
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

    // Verifies that a nonexistent knowledge item returns HTTP 404.
    @Test
    void shouldReturnNotFoundWhenKnowledgeItemDoesNotExist()
            throws Exception {

        Long missingId = 99L;

        when(knowledgeItemService.getKnowledgeItemById(
                USER_ID,
                missingId
        )).thenThrow(new KnowledgeItemNotFoundException(missingId));

        mockMvc.perform(get(BASE_URL + "/{id}", missingId)
                        .with(authenticatedUser(USER_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message")
                        .value("Knowledge item not found with ID: 99"));

        verify(knowledgeItemService)
                .getKnowledgeItemById(USER_ID, missingId);
    }

    // Verifies that unauthenticated creation is rejected.
    @Test
    void shouldRejectUnauthenticatedCreateRequest()
            throws Exception {

        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Java Guide",
                                    "sourceUrl": null,
                                    "content": "Java learning material"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(
                        "WWW-Authenticate",
                        "Bearer"
                ))
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that unauthenticated listing is rejected.
    @Test
    void shouldRejectUnauthenticatedListRequest()
            throws Exception {

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that unauthenticated item retrieval is rejected.
    @Test
    void shouldRejectUnauthenticatedGetByIdRequest()
            throws Exception {

        mockMvc.perform(get(BASE_URL + "/{id}", ITEM_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that unauthenticated updates are rejected.
    @Test
    void shouldRejectUnauthenticatedUpdateRequest()
            throws Exception {

        mockMvc.perform(put(BASE_URL + "/{id}", ITEM_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Updated Guide",
                                    "sourceUrl": null,
                                    "content": "Updated content"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that unauthenticated deletion is rejected.
    @Test
    void shouldRejectUnauthenticatedDeleteRequest()
            throws Exception {

        mockMvc.perform(delete(BASE_URL + "/{id}", ITEM_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        verifyNoInteractions(knowledgeItemService);
    }

    // Verifies that a user without saved knowledge receives an empty list.
    @Test
    void shouldReturnEmptyListForUserWithoutKnowledgeItems()
            throws Exception {

        when(knowledgeItemService.getAllKnowledgeItems(OTHER_USER_ID))
                .thenReturn(List.of());

        mockMvc.perform(get(BASE_URL)
                        .with(authenticatedUser(OTHER_USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(knowledgeItemService)
                .getAllKnowledgeItems(OTHER_USER_ID);
    }

    // Verifies that accessing another user's item returns HTTP 404.
    @Test
    void shouldReturnNotFoundForAnotherUsersKnowledgeItem()
            throws Exception {

        when(knowledgeItemService.getKnowledgeItemById(
                OTHER_USER_ID,
                ITEM_ID
        )).thenThrow(new KnowledgeItemNotFoundException(ITEM_ID));

        mockMvc.perform(get(BASE_URL + "/{id}", ITEM_ID)
                        .with(authenticatedUser(OTHER_USER_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        verify(knowledgeItemService)
                .getKnowledgeItemById(OTHER_USER_ID, ITEM_ID);
    }

    // Verifies that updating another user's item returns HTTP 404.
    @Test
    void shouldReturnNotFoundWhenUpdatingAnotherUsersItem()
            throws Exception {

        when(knowledgeItemService.updateKnowledgeItem(
                OTHER_USER_ID,
                ITEM_ID,
                "Unauthorized Update",
                null,
                "Unauthorized content"
        )).thenThrow(new KnowledgeItemNotFoundException(ITEM_ID));

        mockMvc.perform(put(BASE_URL + "/{id}", ITEM_ID)
                        .with(authenticatedUser(OTHER_USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Unauthorized Update",
                                    "sourceUrl": null,
                                    "content": "Unauthorized content"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        verify(knowledgeItemService).updateKnowledgeItem(
                OTHER_USER_ID,
                ITEM_ID,
                "Unauthorized Update",
                null,
                "Unauthorized content"
        );
    }

    // Verifies that deleting another user's item returns HTTP 404.
    @Test
    void shouldReturnNotFoundWhenDeletingAnotherUsersItem()
            throws Exception {

        doThrow(new KnowledgeItemNotFoundException(ITEM_ID))
                .when(knowledgeItemService)
                .deleteKnowledgeItem(OTHER_USER_ID, ITEM_ID);

        mockMvc.perform(delete(BASE_URL + "/{id}", ITEM_ID)
                        .with(authenticatedUser(OTHER_USER_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        verify(knowledgeItemService)
                .deleteKnowledgeItem(OTHER_USER_ID, ITEM_ID);
    }
}