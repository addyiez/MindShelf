package com.mindshelf.capture;

import com.mindshelf.auth.AuthService;
import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.knowledge.KnowledgeItemRequestDto;
import com.mindshelf.support.MockAiServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Verifies authenticated webpage capture and cross-user knowledge isolation.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@MockAiServices
class WebpageCaptureIsolationIntegrationTest {

    private static final String CAPTURE_URL =
            "/api/v1/capture/webpage";

    private static final String KNOWLEDGE_URL =
            "/api/v1/knowledge-items";

    private static final String TEST_DATABASE =
            "mindshelf_test";

    private static final String PASSWORD =
            "MindShelf@123";

    private static final String USER_A_URL =
            "https://example.com/spring-boot";

    private static final String USER_A_TITLE =
            "Spring Boot Architecture";

    private static final String USER_A_CONTENT =
            "Spring Boot simplifies Java backend development.";

    private static final String USER_B_URL =
            "https://example.com/docker";

    private static final String USER_B_TITLE =
            "Docker Architecture";

    private static final String USER_B_CONTENT =
            "Docker provides isolated application containers.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuthService authService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private WebpageContentExtractor webpageContentExtractor;

    private final List<String> testEmails = new ArrayList<>();

    private AuthResponseDto userA;

    private AuthResponseDto userB;

    // Creates independent authenticated users and deterministic webpage fixtures.
    @BeforeEach
    void setUp() {

        assertTestDatabase();

        testEmails.clear();

        userA = registerUser("Capture Isolation User A");

        userB = registerUser("Capture Isolation User B");

        when(webpageContentExtractor.extract(USER_A_URL))
                .thenReturn(
                        new WebpageContent(
                                USER_A_TITLE,
                                USER_A_URL,
                                USER_A_CONTENT
                        )
                );

        when(webpageContentExtractor.extract(USER_B_URL))
                .thenReturn(
                        new WebpageContent(
                                USER_B_TITLE,
                                USER_B_URL,
                                USER_B_CONTENT
                        )
                );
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

    // Verifies that a captured webpage belongs to the authenticated user.
    @Test
    void shouldAssignCapturedWebpageToAuthenticatedUser()
            throws Exception {

        Long itemId = captureUserAWebpage();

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

        verify(webpageContentExtractor)
                .extract(USER_A_URL);
    }

    // Verifies that extracted webpage details are persisted correctly.
    @Test
    void shouldPersistExtractedWebpageDetails()
            throws Exception {

        Long itemId = captureUserAWebpage();

        assertEquals(
                USER_A_TITLE,
                findItemTitle(itemId)
        );

        assertEquals(
                USER_A_URL,
                findItemSourceUrl(itemId)
        );

        assertEquals(
                USER_A_CONTENT,
                findItemContent(itemId)
        );
    }

    // Verifies that different users capture independently owned webpages.
    @Test
    void shouldCaptureIndependentWebpagesForDifferentUsers()
            throws Exception {

        Long firstItemId = captureUserAWebpage();

        Long secondItemId = captureUserBWebpage();

        assertNotEquals(
                firstItemId,
                secondItemId
        );

        assertEquals(
                userA.user().id(),
                findItemOwner(firstItemId)
        );

        assertEquals(
                userB.user().id(),
                findItemOwner(secondItemId)
        );

        assertEquals(
                1L,
                countUserItems(userA.user().id())
        );

        assertEquals(
                1L,
                countUserItems(userB.user().id())
        );
    }

    // Verifies that capturing the same URL does not merge user ownership.
    @Test
    void shouldAllowDifferentUsersToCaptureSameWebpage()
            throws Exception {

        Long firstItemId = captureWebpage(
                userA,
                USER_A_URL
        );

        Long secondItemId = captureWebpage(
                userB,
                USER_A_URL
        );

        assertNotEquals(
                firstItemId,
                secondItemId
        );

        assertEquals(
                userA.user().id(),
                findItemOwner(firstItemId)
        );

        assertEquals(
                userB.user().id(),
                findItemOwner(secondItemId)
        );

        assertEquals(
                USER_A_URL,
                findItemSourceUrl(firstItemId)
        );

        assertEquals(
                USER_A_URL,
                findItemSourceUrl(secondItemId)
        );

        verify(webpageContentExtractor, times(2))
                .extract(USER_A_URL);
    }

    // Verifies that the resolved webpage URL is stored after extraction.
    @Test
    void shouldPersistResolvedWebpageUrl()
            throws Exception {

        String redirectedUrl =
                "https://example.com/articles/spring-boot";

        when(webpageContentExtractor.extract(USER_A_URL))
                .thenReturn(
                        new WebpageContent(
                                USER_A_TITLE,
                                redirectedUrl,
                                USER_A_CONTENT
                        )
                );

        Long itemId = captureUserAWebpage();

        assertEquals(
                redirectedUrl,
                findItemSourceUrl(itemId)
        );

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );
    }

    // Verifies that captured webpages appear only in their owner's library.
    @Test
    void shouldListOnlyOwnedCapturedWebpages()
            throws Exception {

        Long firstItemId = captureUserAWebpage();

        Long secondItemId = captureUserBWebpage();

        mockMvc.perform(
                        authenticated(
                                get(KNOWLEDGE_URL),
                                userA
                        )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(firstItemId))
                .andExpect(jsonPath("$[0].content").value(USER_A_CONTENT));

        mockMvc.perform(
                        authenticated(
                                get(KNOWLEDGE_URL),
                                userB
                        )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(secondItemId))
                .andExpect(jsonPath("$[0].content").value(USER_B_CONTENT));
    }

    // Verifies that another user's captured webpages do not appear in an empty library.
    @Test
    void shouldReturnEmptyLibraryForUserWithoutCapturedWebpages()
            throws Exception {

        captureUserAWebpage();

        mockMvc.perform(
                        authenticated(
                                get(KNOWLEDGE_URL),
                                userB
                        )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that an owner can retrieve a captured webpage.
    @Test
    void shouldRetrieveOwnedCapturedWebpage()
            throws Exception {

        Long itemId = captureUserAWebpage();

        mockMvc.perform(
                        authenticated(
                                get(KNOWLEDGE_URL + "/{id}", itemId),
                                userA
                        )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(itemId))
                .andExpect(jsonPath("$.title").value(USER_A_TITLE))
                .andExpect(jsonPath("$.sourceUrl").value(USER_A_URL))
                .andExpect(jsonPath("$.content").value(USER_A_CONTENT));
    }

    // Verifies that another user cannot retrieve a captured webpage.
    @Test
    void shouldRejectRetrievalOfAnotherUsersCapturedWebpage()
            throws Exception {

        Long itemId = captureUserAWebpage();

        mockMvc.perform(
                        authenticated(
                                get(KNOWLEDGE_URL + "/{id}", itemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound());

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );
    }

    // Verifies that captured webpage ownership is enforced in both directions.
    @Test
    void shouldPreventBothUsersFromReadingEachOthersCapturedWebpages()
            throws Exception {

        Long firstItemId = captureUserAWebpage();

        Long secondItemId = captureUserBWebpage();

        mockMvc.perform(
                        authenticated(
                                get(KNOWLEDGE_URL + "/{id}", firstItemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        authenticated(
                                get(KNOWLEDGE_URL + "/{id}", secondItemId),
                                userA
                        )
                )
                .andExpect(status().isNotFound());
    }

    // Verifies that an owner can update a captured webpage.
    @Test
    void shouldUpdateOwnedCapturedWebpage()
            throws Exception {

        Long itemId = captureUserAWebpage();

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Updated Spring Boot Architecture",
                        USER_A_URL,
                        "Updated webpage notes."
                );

        mockMvc.perform(
                        authenticated(
                                put(KNOWLEDGE_URL + "/{id}", itemId),
                                userA
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk())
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

    // Verifies that another user cannot modify a captured webpage.
    @Test
    void shouldRejectUpdateOfAnotherUsersCapturedWebpage()
            throws Exception {

        Long itemId = captureUserAWebpage();

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Unauthorized Update",
                        USER_B_URL,
                        "Unauthorized webpage modification."
                );

        mockMvc.perform(
                        authenticated(
                                put(KNOWLEDGE_URL + "/{id}", itemId),
                                userB
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isNotFound());

        assertEquals(
                USER_A_TITLE,
                findItemTitle(itemId)
        );

        assertEquals(
                USER_A_URL,
                findItemSourceUrl(itemId)
        );

        assertEquals(
                USER_A_CONTENT,
                findItemContent(itemId)
        );

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );
    }

    // Verifies that an owner can delete a captured webpage.
    @Test
    void shouldDeleteOwnedCapturedWebpage()
            throws Exception {

        Long itemId = captureUserAWebpage();

        mockMvc.perform(
                        authenticated(
                                delete(KNOWLEDGE_URL + "/{id}", itemId),
                                userA
                        )
                )
                .andExpect(status().isNoContent());

        assertEquals(
                0L,
                countItemsById(itemId)
        );
    }

    // Verifies that another user cannot delete a captured webpage.
    @Test
    void shouldRejectDeletionOfAnotherUsersCapturedWebpage()
            throws Exception {

        Long itemId = captureUserAWebpage();

        mockMvc.perform(
                        authenticated(
                                delete(KNOWLEDGE_URL + "/{id}", itemId),
                                userB
                        )
                )
                .andExpect(status().isNotFound());

        assertEquals(
                1L,
                countItemsById(itemId)
        );

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );
    }

    // Verifies that deleting one capture preserves another user's identical capture.
    @Test
    void shouldPreserveOtherUsersCaptureOfSameWebpage()
            throws Exception {

        Long firstItemId = captureWebpage(
                userA,
                USER_A_URL
        );

        Long secondItemId = captureWebpage(
                userB,
                USER_A_URL
        );

        mockMvc.perform(
                        authenticated(
                                delete(KNOWLEDGE_URL + "/{id}", firstItemId),
                                userA
                        )
                )
                .andExpect(status().isNoContent());

        assertEquals(
                0L,
                countItemsById(firstItemId)
        );

        assertEquals(
                1L,
                countItemsById(secondItemId)
        );

        assertEquals(
                userB.user().id(),
                findItemOwner(secondItemId)
        );

        assertEquals(
                USER_A_CONTENT,
                findItemContent(secondItemId)
        );
    }

    // Verifies that a client-supplied user ID cannot override capture ownership.
    @Test
    void shouldIgnoreClientSuppliedUserIdDuringCapture()
            throws Exception {

        Map<String, Object> request = Map.of(
                "url", USER_A_URL,
                "userId", userB.user().id()
        );

        JsonNode response = readResponse(
                mockMvc.perform(
                                authenticated(
                                        post(CAPTURE_URL),
                                        userA
                                )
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

    // Verifies that a query parameter cannot override capture ownership.
    @Test
    void shouldIgnoreClientSuppliedUserIdQueryParameter()
            throws Exception {

        WebpageCaptureRequestDto request =
                new WebpageCaptureRequestDto(USER_A_URL);

        JsonNode response = readResponse(
                mockMvc.perform(
                                authenticated(
                                        post(CAPTURE_URL),
                                        userA
                                )
                                        .param(
                                                "userId",
                                                userB.user().id().toString()
                                        )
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

    // Verifies that client-supplied content cannot replace extracted webpage data.
    @Test
    void shouldUseExtractedContentInsteadOfClientSuppliedContent()
            throws Exception {

        Map<String, Object> request = Map.of(
                "url", USER_A_URL,
                "title", "Client Supplied Title",
                "content", "Client supplied content.",
                "sourceUrl", USER_B_URL
        );

        JsonNode response = readResponse(
                mockMvc.perform(
                                authenticated(
                                        post(CAPTURE_URL),
                                        userA
                                )
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(request))
                        )
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.title").value(USER_A_TITLE))
                        .andExpect(jsonPath("$.content").value(USER_A_CONTENT))
                        .andExpect(jsonPath("$.sourceUrl").value(USER_A_URL))
        );

        Long itemId = response.get("id").asLong();

        assertEquals(
                USER_A_CONTENT,
                findItemContent(itemId)
        );

        assertEquals(
                USER_A_URL,
                findItemSourceUrl(itemId)
        );
    }

    // Verifies that unauthenticated requests are rejected before webpage extraction.
    @Test
    void shouldRejectUnauthenticatedCaptureBeforeExtraction()
            throws Exception {

        WebpageCaptureRequestDto request =
                new WebpageCaptureRequestDto(USER_A_URL);

        mockMvc.perform(
                        post(CAPTURE_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(webpageContentExtractor);

        assertNoCapturedItems();
    }

    // Verifies that a malformed bearer token cannot trigger webpage extraction.
    @Test
    void shouldRejectMalformedAccessTokenBeforeExtraction()
            throws Exception {

        WebpageCaptureRequestDto request =
                new WebpageCaptureRequestDto(USER_A_URL);

        mockMvc.perform(
                        post(CAPTURE_URL)
                                .header(
                                        "Authorization",
                                        "Bearer invalid-token"
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(webpageContentExtractor);

        assertNoCapturedItems();
    }

    // Verifies that a tampered JWT cannot trigger webpage extraction.
    @Test
    void shouldRejectTamperedAccessTokenBeforeExtraction()
            throws Exception {

        WebpageCaptureRequestDto request =
                new WebpageCaptureRequestDto(USER_A_URL);

        String tamperedToken = tamperTokenSignature(
                userA.accessToken()
        );

        mockMvc.perform(
                        post(CAPTURE_URL)
                                .header(
                                        "Authorization",
                                        "Bearer " + tamperedToken
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(webpageContentExtractor);

        assertNoCapturedItems();
    }

    // Verifies that refresh tokens cannot authenticate webpage capture requests.
    @Test
    void shouldRejectRefreshTokenBeforeExtraction()
            throws Exception {

        WebpageCaptureRequestDto request =
                new WebpageCaptureRequestDto(USER_A_URL);

        mockMvc.perform(
                        post(CAPTURE_URL)
                                .header(
                                        "Authorization",
                                        "Bearer " + userA.refreshToken()
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(webpageContentExtractor);

        assertNoCapturedItems();
    }

    // Verifies that a blank URL is rejected before webpage extraction.
    @Test
    void shouldRejectBlankUrlBeforeExtraction()
            throws Exception {

        performCapture(userA, " ")
                .andExpect(status().isBadRequest());

        verifyNoInteractions(webpageContentExtractor);

        assertNoCapturedItems();
    }

    // Verifies that a missing URL is rejected before webpage extraction.
    @Test
    void shouldRejectMissingUrlBeforeExtraction()
            throws Exception {

        mockMvc.perform(
                        authenticated(
                                post(CAPTURE_URL),
                                userA
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(webpageContentExtractor);

        assertNoCapturedItems();
    }

    // Verifies that oversized URLs are rejected before webpage extraction.
    @Test
    void shouldRejectOversizedUrlBeforeExtraction()
            throws Exception {

        String oversizedUrl =
                "https://example.com/" + "a".repeat(2048);

        performCapture(userA, oversizedUrl)
                .andExpect(status().isBadRequest());

        verifyNoInteractions(webpageContentExtractor);

        assertNoCapturedItems();
    }

    // Verifies that malformed JSON cannot trigger webpage extraction.
    @Test
    void shouldRejectMalformedJsonBeforeExtraction()
            throws Exception {

        mockMvc.perform(
                        authenticated(
                                post(CAPTURE_URL),
                                userA
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"url\":")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(webpageContentExtractor);

        assertNoCapturedItems();
    }

    // Verifies that extraction rejection does not persist a knowledge item.
    @Test
    void shouldNotPersistKnowledgeWhenExtractionRejectsUrl()
            throws Exception {

        String rejectedUrl =
                "https://example.com/rejected";

        assertExtractionFailure(
                rejectedUrl,
                "Invalid webpage URL",
                HttpStatus.BAD_REQUEST
        );
    }

    // Verifies that an upstream webpage failure does not persist knowledge.
    @Test
    void shouldNotPersistKnowledgeWhenWebpageIsUnavailable()
            throws Exception {

        assertExtractionFailure(
                USER_A_URL,
                "Unable to access webpage. HTTP status: 503",
                HttpStatus.BAD_GATEWAY
        );
    }

    // Verifies that a webpage timeout does not persist knowledge.
    @Test
    void shouldNotPersistKnowledgeWhenExtractionTimesOut()
            throws Exception {

        assertExtractionFailure(
                USER_A_URL,
                "Webpage request timed out",
                HttpStatus.GATEWAY_TIMEOUT
        );
    }

    // Verifies that an unreadable webpage does not persist knowledge.
    @Test
    void shouldNotPersistKnowledgeWhenWebpageHasNoReadableContent()
            throws Exception {

        assertExtractionFailure(
                USER_A_URL,
                "No readable content found on the webpage",
                HttpStatus.UNPROCESSABLE_CONTENT
        );
    }

    // Verifies that a failed capture does not affect another user's knowledge.
    @Test
    void shouldPreserveOtherUsersKnowledgeWhenCaptureFails()
            throws Exception {

        Long otherItemId = captureUserBWebpage();

        when(webpageContentExtractor.extract(USER_A_URL))
                .thenThrow(
                        new WebpageExtractionException(
                                "Webpage request timed out",
                                HttpStatus.GATEWAY_TIMEOUT
                        )
                );

        performCapture(userA, USER_A_URL)
                .andExpect(status().isGatewayTimeout());

        assertEquals(
                0L,
                countUserItems(userA.user().id())
        );

        assertEquals(
                1L,
                countUserItems(userB.user().id())
        );

        assertEquals(
                USER_B_CONTENT,
                findItemContent(otherItemId)
        );

        assertEquals(
                userB.user().id(),
                findItemOwner(otherItemId)
        );
    }

    // Verifies that a failed capture can be retried successfully.
    @Test
    void shouldAllowSuccessfulCaptureAfterExtractionFailure()
            throws Exception {

        when(webpageContentExtractor.extract(USER_A_URL))
                .thenThrow(
                        new WebpageExtractionException(
                                "Webpage request timed out",
                                HttpStatus.GATEWAY_TIMEOUT
                        )
                )
                .thenReturn(
                        new WebpageContent(
                                USER_A_TITLE,
                                USER_A_URL,
                                USER_A_CONTENT
                        )
                );

        performCapture(userA, USER_A_URL)
                .andExpect(status().isGatewayTimeout());

        assertNoCapturedItems();

        Long itemId = captureUserAWebpage();

        assertEquals(
                userA.user().id(),
                findItemOwner(itemId)
        );

        assertEquals(
                1L,
                countUserItems(userA.user().id())
        );

        verify(webpageContentExtractor, times(2))
                .extract(USER_A_URL);
    }

    // Verifies that captured knowledge responses do not expose account details.
    @Test
    void shouldNotExposeAccountDetailsInCaptureResponse()
            throws Exception {

        performCapture(userA, USER_A_URL)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    // Registers and tracks an independent test account.
    private AuthResponseDto registerUser(String name) {

        String email = "capture-isolation-"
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

    // Captures the first webpage using User A's authenticated session.
    private Long captureUserAWebpage()
            throws Exception {

        return captureWebpage(
                userA,
                USER_A_URL
        );
    }

    // Captures the second webpage using User B's authenticated session.
    private Long captureUserBWebpage()
            throws Exception {

        return captureWebpage(
                userB,
                USER_B_URL
        );
    }

    // Captures a webpage through the HTTP endpoint and returns its item ID.
    private Long captureWebpage(
            AuthResponseDto authentication,
            String url
    ) throws Exception {

        JsonNode response = readResponse(
                performCapture(authentication, url)
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.id").isNumber())
        );

        return response.get("id").asLong();
    }

    // Sends an authenticated webpage capture request.
    private ResultActions performCapture(
            AuthResponseDto authentication,
            String url
    ) throws Exception {

        WebpageCaptureRequestDto request =
                new WebpageCaptureRequestDto(url);

        return mockMvc.perform(
                authenticated(
                        post(CAPTURE_URL),
                        authentication
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
        );
    }

    // Attaches a real JWT access token to an HTTP request.
    private MockHttpServletRequestBuilder authenticated(
            MockHttpServletRequestBuilder request,
            AuthResponseDto authentication
    ) {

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

    // Verifies extraction error mapping and absence of persisted knowledge.
    private void assertExtractionFailure(
            String url,
            String message,
            HttpStatus expectedStatus
    ) throws Exception {

        when(webpageContentExtractor.extract(url))
                .thenThrow(
                        new WebpageExtractionException(
                                message,
                                expectedStatus
                        )
                );

        performCapture(userA, url)
                .andExpect(status().is(expectedStatus.value()))
                .andExpect(jsonPath("$.status").value(expectedStatus.value()))
                .andExpect(jsonPath("$.message").value(message));

        verify(webpageContentExtractor)
                .extract(url);

        assertNoCapturedItems();
    }

    // Verifies that neither test account owns persisted knowledge.
    private void assertNoCapturedItems() {

        assertEquals(
                0L,
                countUserItems(userA.user().id())
        );

        assertEquals(
                0L,
                countUserItems(userB.user().id())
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

    // Retrieves the actual persisted owner of a captured webpage.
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

    // Retrieves the persisted title of a captured webpage.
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

    // Retrieves the persisted source URL of a captured webpage.
    private String findItemSourceUrl(Long itemId) {

        return jdbcTemplate.queryForObject("""
                SELECT source_url
                FROM knowledge_items
                WHERE id = ?
                """,
                String.class,
                itemId
        );
    }

    // Retrieves the persisted content of a captured webpage.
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

    // Counts persisted knowledge items belonging to a user.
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
                "Capture isolation tests must use mindshelf_test"
        );
    }
}