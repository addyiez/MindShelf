package com.mindshelf.knowledge;

import com.mindshelf.auth.AuthService;
import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.support.MockAiServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Verifies knowledge item ownership using real authentication and persistence.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@MockAiServices
class KnowledgeItemIsolationIntegrationTest {

    private static final String BASE_URL =
            "/api/v1/knowledge-items";

    private static final String TEST_DATABASE =
            "mindshelf_test";

    private static final String PASSWORD =
            "MindShelf@123";

    private static final String USER_A_TITLE =
            "Private Spring Boot Notes";

    private static final String USER_A_CONTENT =
            "Private knowledge belonging exclusively to User A.";

    private static final String USER_B_TITLE =
            "Private Docker Notes";

    private static final String USER_B_CONTENT =
            "Private knowledge belonging exclusively to User B.";

    private static final String SOURCE_URL =
            "https://example.com/knowledge";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuthService authService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> testEmails = new ArrayList<>();

    private AuthResponseDto userA;

    private AuthResponseDto userB;

    // Creates two independent authenticated users for each test.
    @BeforeEach
    void setUp() {

        assertTestDatabase();

        testEmails.clear();

        userA = registerUser("Isolation User A");

        userB = registerUser("Isolation User B");
    }

    // Removes only knowledge and accounts created by the current test.
    @AfterEach
    void tearDown() {

        assertTestDatabase();

        for (String email : testEmails) {

            jdbcTemplate.update("""
                    DELETE FROM knowledge_items
                    WHERE user_id IN (
                        SELECT id FROM users WHERE email = ?
                    )
                    """, email);

            jdbcTemplate.update("""
                    DELETE FROM refresh_tokens
                    WHERE user_id IN (
                        SELECT id FROM users WHERE email = ?
                    )
                    """, email);

            jdbcTemplate.update("""
                    DELETE FROM users
                    WHERE email = ?
                    """, email);
        }

        testEmails.clear();
    }

    // Verifies that a created item belongs to the authenticated user.
    @Test
    void shouldAssignKnowledgeItemToAuthenticatedUser()
            throws Exception {

        Long itemId = createUserAItem();

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );

        assertEquals(
                1L,
                countUserItems(userA.user().id())
        );

        assertEquals(
                0L,
                countUserItems(userB.user().id())
        );
    }

    // Verifies that different users can create independently owned items.
    @Test
    void shouldCreateIndependentKnowledgeItemsForDifferentUsers()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createUserBItem();

        assertNotEquals(firstItemId, secondItemId);

        assertEquals(
                userA.user().id(),
                findItemOwner(firstItemId)
        );

        assertEquals(
                userB.user().id(),
                findItemOwner(secondItemId)
        );
    }

    // Verifies that listing knowledge returns only the user's own items.
    @Test
    void shouldListOnlyOwnedKnowledgeItems()
            throws Exception {

        Long firstItemId = createUserAItem();

        createUserBItem();

        mockMvc.perform(
                        authenticated(get(BASE_URL), userA)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(firstItemId))
                .andExpect(jsonPath("$[0].title").value(USER_A_TITLE))
                .andExpect(jsonPath("$[0].content").value(USER_A_CONTENT));
    }

    // Verifies that ownership filtering applies independently to both users.
    @Test
    void shouldIsolateKnowledgeListsForBothUsers()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createUserBItem();

        mockMvc.perform(
                        authenticated(get(BASE_URL), userA)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(firstItemId));

        mockMvc.perform(
                        authenticated(get(BASE_URL), userB)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(secondItemId));
    }

    // Verifies that a user without knowledge receives an empty list.
    @Test
    void shouldReturnEmptyListWhenUserOwnsNoItems()
            throws Exception {

        createUserAItem();

        mockMvc.perform(
                        authenticated(get(BASE_URL), userB)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that all owned items are returned without unrelated items.
    @Test
    void shouldReturnMultipleOwnedItemsWithoutOtherUserItems()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createItem(
                userA,
                "Java Concurrency Notes",
                "Private concurrency knowledge."
        );

        Long otherItemId = createUserBItem();

        JsonNode response = readResponse(
                mockMvc.perform(
                                authenticated(get(BASE_URL), userA)
                        )
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(2))
        );

        List<Long> returnedIds = new ArrayList<>();

        for (JsonNode item : response) {

            returnedIds.add(item.get("id").asLong());
        }

        assertTrue(returnedIds.contains(firstItemId));

        assertTrue(returnedIds.contains(secondItemId));

        assertFalse(returnedIds.contains(otherItemId));
    }

    // Verifies that a user can retrieve an owned knowledge item.
    @Test
    void shouldRetrieveOwnedKnowledgeItem()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", itemId),
                                userA
                        )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(itemId))
                .andExpect(jsonPath("$.title").value(USER_A_TITLE))
                .andExpect(jsonPath("$.content").value(USER_A_CONTENT));
    }

    // Verifies that another user's knowledge item cannot be retrieved.
    @Test
    void shouldRejectRetrievalOfAnotherUsersKnowledgeItem()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", itemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound());

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );
    }

    // Verifies that ownership restrictions apply in both directions.
    @Test
    void shouldPreventBothUsersFromReadingEachOthersItems()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createUserBItem();

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", firstItemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", secondItemId),
                                userA
                        )
                )
                .andExpect(status().isNotFound());
    }

    // Verifies that missing and foreign items return the same HTTP status.
    @Test
    void shouldReturnNotFoundForMissingAndForeignItems()
            throws Exception {

        Long foreignItemId = createUserAItem();

        Long missingItemId = Long.MAX_VALUE;

        assertEquals(0L, countItemsById(missingItemId));

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", foreignItemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", missingItemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    // Verifies that a user can update an owned knowledge item.
    @Test
    void shouldUpdateOwnedKnowledgeItem()
            throws Exception {

        Long itemId = createUserAItem();

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Updated Spring Boot Notes",
                        SOURCE_URL,
                        "Updated private knowledge."
                );

        mockMvc.perform(
                        authenticated(
                                put(BASE_URL + "/{id}", itemId),
                                userA
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(itemId))
                .andExpect(jsonPath("$.title").value(request.title()))
                .andExpect(jsonPath("$.content").value(request.content()));

        assertEquals(
                request.title(),
                findItemTitle(itemId)
        );

        assertEquals(
                request.content(),
                findItemContent(itemId)
        );

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );
    }

    // Verifies that another user cannot update an owned knowledge item.
    @Test
    void shouldRejectUpdateOfAnotherUsersKnowledgeItem()
            throws Exception {

        Long itemId = createUserAItem();

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Unauthorized Update",
                        SOURCE_URL,
                        "Unauthorized content modification."
                );

        mockMvc.perform(
                        authenticated(
                                put(BASE_URL + "/{id}", itemId),
                                userB
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isNotFound());

        assertEquals(USER_A_TITLE, findItemTitle(itemId));

        assertEquals(USER_A_CONTENT, findItemContent(itemId));

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );
    }

    // Verifies that updating one user's item does not modify another user's item.
    @Test
    void shouldPreserveOtherUsersKnowledgeDuringUpdate()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createUserBItem();

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Updated User A Knowledge",
                        SOURCE_URL,
                        "Updated User A content."
                );

        mockMvc.perform(
                        authenticated(
                                put(BASE_URL + "/{id}", firstItemId),
                                userA
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk());

        assertEquals(USER_B_TITLE, findItemTitle(secondItemId));

        assertEquals(USER_B_CONTENT, findItemContent(secondItemId));

        assertEquals(
                userB.user().id(),
                findItemOwner(secondItemId)
        );
    }

    // Verifies that a user can delete an owned knowledge item.
    @Test
    void shouldDeleteOwnedKnowledgeItem()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        authenticated(
                                delete(BASE_URL + "/{id}", itemId),
                                userA
                        )
                )
                .andExpect(status().isNoContent());

        assertEquals(0L, countItemsById(itemId));

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", itemId),
                                userA
                        )
                )
                .andExpect(status().isNotFound());
    }

    // Verifies that another user cannot delete an owned knowledge item.
    @Test
    void shouldRejectDeletionOfAnotherUsersKnowledgeItem()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        authenticated(
                                delete(BASE_URL + "/{id}", itemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound());

        assertEquals(1L, countItemsById(itemId));

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );

        assertEquals(USER_A_CONTENT, findItemContent(itemId));
    }

    // Verifies that deleting an owned item preserves another user's knowledge.
    @Test
    void shouldPreserveOtherUsersKnowledgeDuringDeletion()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createUserBItem();

        mockMvc.perform(
                        authenticated(
                                delete(BASE_URL + "/{id}", firstItemId),
                                userA
                        )
                )
                .andExpect(status().isNoContent());

        assertEquals(0L, countItemsById(firstItemId));

        assertEquals(1L, countItemsById(secondItemId));

        assertEquals(USER_B_CONTENT, findItemContent(secondItemId));

        assertEquals(
                userB.user().id(),
                findItemOwner(secondItemId)
        );
    }

    // Verifies that a supplied user ID cannot override ownership during creation.
    @Test
    void shouldIgnoreClientSuppliedUserIdDuringCreation()
            throws Exception {

        Map<String, Object> request = Map.of(
                "title", USER_A_TITLE,
                "sourceUrl", SOURCE_URL,
                "content", USER_A_CONTENT,
                "userId", userB.user().id()
        );

        JsonNode response = readResponse(
                mockMvc.perform(
                                authenticated(post(BASE_URL), userA)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(request))
                        )
                        .andExpect(status().isCreated())
        );

        Long itemId = response.get("id").asLong();

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );

        assertEquals(
                0L,
                countUserItems(userB.user().id())
        );
    }

    // Verifies that an item cannot be transferred using a supplied user ID.
    @Test
    void shouldPreventOwnershipTransferDuringUpdate()
            throws Exception {

        Long itemId = createUserAItem();

        Map<String, Object> request = Map.of(
                "title", "Updated Knowledge",
                "sourceUrl", SOURCE_URL,
                "content", "Updated private content.",
                "userId", userB.user().id()
        );

        mockMvc.perform(
                        authenticated(
                                put(BASE_URL + "/{id}", itemId),
                                userA
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk());

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );

        assertEquals(
                0L,
                countUserItems(userB.user().id())
        );

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", itemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound());
    }

    // Verifies that supplying the owner's ID cannot authorize a foreign update.
    @Test
    void shouldRejectForeignUpdateWithSpoofedOwnerId()
            throws Exception {

        Long itemId = createUserAItem();

        Map<String, Object> request = Map.of(
                "title", "Unauthorized Update",
                "sourceUrl", SOURCE_URL,
                "content", "Unauthorized content.",
                "userId", userA.user().id()
        );

        mockMvc.perform(
                        authenticated(
                                put(BASE_URL + "/{id}", itemId),
                                userB
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isNotFound());

        assertEquals(USER_A_TITLE, findItemTitle(itemId));

        assertEquals(USER_A_CONTENT, findItemContent(itemId));
    }

    // Verifies that a supplied query parameter cannot override authenticated identity.
    @Test
    void shouldIgnoreClientSuppliedUserIdDuringListing()
            throws Exception {

        createUserAItem();

        Long otherItemId = createUserBItem();

        mockMvc.perform(
                        authenticated(get(BASE_URL), userB)
                                .param(
                                        "userId",
                                        userA.user().id().toString()
                                )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(otherItemId))
                .andExpect(jsonPath("$[0].content").value(USER_B_CONTENT));
    }

    // Verifies that a query parameter cannot authorize access to a foreign item.
    @Test
    void shouldRejectForeignRetrievalWithSpoofedOwnerId()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", itemId),
                                userB
                        )
                                .param(
                                        "userId",
                                        userA.user().id().toString()
                                )
                )
                .andExpect(status().isNotFound());
    }

    // Verifies that a query parameter cannot authorize deletion of a foreign item.
    @Test
    void shouldRejectForeignDeletionWithSpoofedOwnerId()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        authenticated(
                                delete(BASE_URL + "/{id}", itemId),
                                userB
                        )
                                .param(
                                        "userId",
                                        userA.user().id().toString()
                                )
                )
                .andExpect(status().isNotFound());

        assertEquals(1L, countItemsById(itemId));
    }

    // Verifies that unauthenticated users cannot create knowledge.
    @Test
    void shouldRejectUnauthenticatedCreation()
            throws Exception {

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        USER_A_TITLE,
                        SOURCE_URL,
                        USER_A_CONTENT
                );

        mockMvc.perform(
                        post(BASE_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        assertEquals(
                0L,
                countUserItems(userA.user().id())
        );

        assertEquals(
                0L,
                countUserItems(userB.user().id())
        );
    }

    // Verifies that unauthenticated users cannot list knowledge.
    @Test
    void shouldRejectUnauthenticatedListing()
            throws Exception {

        createUserAItem();

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isUnauthorized());
    }

    // Verifies that unauthenticated users cannot retrieve knowledge.
    @Test
    void shouldRejectUnauthenticatedRetrieval()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        get(BASE_URL + "/{id}", itemId)
                )
                .andExpect(status().isUnauthorized());
    }

    // Verifies that unauthenticated users cannot modify knowledge.
    @Test
    void shouldRejectUnauthenticatedUpdate()
            throws Exception {

        Long itemId = createUserAItem();

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Unauthorized Update",
                        SOURCE_URL,
                        "Unauthorized content."
                );

        mockMvc.perform(
                        put(BASE_URL + "/{id}", itemId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        assertEquals(USER_A_TITLE, findItemTitle(itemId));

        assertEquals(USER_A_CONTENT, findItemContent(itemId));
    }

    // Verifies that unauthenticated users cannot delete knowledge.
    @Test
    void shouldRejectUnauthenticatedDeletion()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        delete(BASE_URL + "/{id}", itemId)
                )
                .andExpect(status().isUnauthorized());

        assertEquals(1L, countItemsById(itemId));
    }

    // Verifies that a tampered JWT cannot provide access to knowledge.
    @Test
    void shouldRejectTamperedAccessToken()
            throws Exception {

        Long itemId = createUserAItem();

        String tamperedToken = tamperTokenSignature(
                userA.accessToken()
        );

        mockMvc.perform(
                        get(BASE_URL + "/{id}", itemId)
                                .header(
                                        "Authorization",
                                        "Bearer " + tamperedToken
                                )
                )
                .andExpect(status().isUnauthorized());
    }

    // Verifies that refresh tokens cannot authenticate knowledge requests.
    @Test
    void shouldRejectRefreshTokenAsAccessToken()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        get(BASE_URL + "/{id}", itemId)
                                .header(
                                        "Authorization",
                                        "Bearer " + userA.refreshToken()
                                )
                )
                .andExpect(status().isUnauthorized());
    }

    // Verifies that administrator privileges do not bypass knowledge ownership.
    @Test
    void shouldRejectAdministratorAccessToAnotherUsersKnowledge()
            throws Exception {

        Long itemId = createUserAItem();

        AuthResponseDto administrator =
                registerAdministrator();

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", itemId),
                                administrator
                        )
                )
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        authenticated(
                                delete(BASE_URL + "/{id}", itemId),
                                administrator
                        )
                )
                .andExpect(status().isNotFound());

        assertEquals(1L, countItemsById(itemId));

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );
    }

    // Verifies that knowledge responses do not expose account ownership details.
    @Test
    void shouldNotExposeAccountDetailsInKnowledgeResponse()
            throws Exception {

        Long itemId = createUserAItem();

        mockMvc.perform(
                        authenticated(
                                get(BASE_URL + "/{id}", itemId),
                                userA
                        )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    // Verifies that invalid creation requests do not persist knowledge.
    @Test
    void shouldRejectInvalidCreationWithoutPersistingKnowledge()
            throws Exception {

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "",
                        SOURCE_URL,
                        ""
                );

        mockMvc.perform(
                        authenticated(post(BASE_URL), userA)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isBadRequest());

        assertEquals(
                0L,
                countUserItems(userA.user().id())
        );

        assertEquals(
                0L,
                countUserItems(userB.user().id())
        );
    }

    // Registers and tracks an independent test account.
    private AuthResponseDto registerUser(String name) {

        String email = "knowledge-isolation-"
                + UUID.randomUUID()
                + "@example.com";

        testEmails.add(email);

        return authService.register(
                new RegisterRequestDto(
                        name,
                        email,
                        PASSWORD
                )
        );
    }

    // Creates an administrator account and obtains a new role-aware JWT.
    private AuthResponseDto registerAdministrator() {

        AuthResponseDto registration =
                registerUser("Isolation Administrator");

        int updatedRows = jdbcTemplate.update("""
                UPDATE users
                SET role = ?
                WHERE id = ?
                """,
                "ADMIN",
                registration.user().id()
        );

        assertEquals(1, updatedRows);

        AuthResponseDto administrator = authService.login(
                new com.mindshelf.auth.dto.LoginRequestDto(
                        registration.user().email(),
                        PASSWORD
                )
        );

        assertEquals(
                "ADMIN",
                administrator.user().role().name()
        );

        return administrator;
    }

    // Creates a private knowledge item belonging to User A.
    private Long createUserAItem() throws Exception {

        return createItem(
                userA,
                USER_A_TITLE,
                USER_A_CONTENT
        );
    }

    // Creates a private knowledge item belonging to User B.
    private Long createUserBItem() throws Exception {

        return createItem(
                userB,
                USER_B_TITLE,
                USER_B_CONTENT
        );
    }

    // Creates knowledge through the authenticated HTTP endpoint.
    private Long createItem(
            AuthResponseDto authentication,
            String title,
            String content) throws Exception {

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        title,
                        SOURCE_URL,
                        content
                );

        JsonNode response = readResponse(
                mockMvc.perform(
                                authenticated(
                                        post(BASE_URL),
                                        authentication
                                )
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(request))
                        )
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.id").isNumber())
                        .andExpect(jsonPath("$.title").value(title))
                        .andExpect(jsonPath("$.content").value(content))
        );

        return response.get("id").asLong();
    }

    // Attaches a real access token to an HTTP request.
    private MockHttpServletRequestBuilder authenticated(
            MockHttpServletRequestBuilder request,
            AuthResponseDto authentication) {

        return request.header(
                "Authorization",
                "Bearer " + authentication.accessToken()
        );
    }

    // Converts an HTTP response into a JSON tree.
    private JsonNode readResponse(ResultActions result)
            throws Exception {

        return objectMapper.readTree(
                result.andReturn()
                        .getResponse()
                        .getContentAsString()
        );
    }

    // Modifies a JWT signature to simulate an invalid access token.
    private String tamperTokenSignature(String token) {

        String[] parts = token.split("\\.");

        assertEquals(3, parts.length);

        char replacement =
                parts[2].charAt(0) == 'A' ? 'B' : 'A';

        parts[2] = replacement + parts[2].substring(1);

        return String.join(".", parts);
    }

    // Retrieves the actual persisted owner of a knowledge item.
    private Long findItemOwner(Long itemId) {

        return jdbcTemplate.queryForObject("""
                SELECT user_id
                FROM knowledge_items
                WHERE id = ?
                """,
                Long.class,
                itemId
        );
    }

    // Retrieves the persisted title of a knowledge item.
    private String findItemTitle(Long itemId) {

        return jdbcTemplate.queryForObject("""
                SELECT title
                FROM knowledge_items
                WHERE id = ?
                """,
                String.class,
                itemId
        );
    }

    // Retrieves the persisted content of a knowledge item.
    private String findItemContent(Long itemId) {

        return jdbcTemplate.queryForObject("""
                SELECT content
                FROM knowledge_items
                WHERE id = ?
                """,
                String.class,
                itemId
        );
    }

    // Counts knowledge items belonging to a specific user.
    private long countUserItems(Long userId) {

        return count("""
                SELECT COUNT(*)
                FROM knowledge_items
                WHERE user_id = ?
                """, userId);
    }

    // Counts persisted knowledge items matching an ID.
    private long countItemsById(Long itemId) {

        return count("""
                SELECT COUNT(*)
                FROM knowledge_items
                WHERE id = ?
                """, itemId);
    }

    // Executes a database count query.
    private long count(String sql, Object... arguments) {

        Long result = jdbcTemplate.queryForObject(
                sql,
                Long.class,
                arguments
        );

        return result == null ? 0L : result;
    }

    // Verifies that integration tests use the dedicated test database.
    private void assertTestDatabase() {

        String database = jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
        );

        assertEquals(
                TEST_DATABASE,
                database,
                "Knowledge isolation tests must use mindshelf_test"
        );
    }
}