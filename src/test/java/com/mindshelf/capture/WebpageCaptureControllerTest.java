package com.mindshelf.capture;

import com.mindshelf.exception.GlobalExceptionHandler;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(WebpageCaptureController.class)
@Import(GlobalExceptionHandler.class)
@ActiveProfiles("test")
class WebpageCaptureControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WebpageContentExtractor webpageContentExtractor;

    @MockitoBean
    private KnowledgeItemService knowledgeItemService;

    @Test
    void shouldCaptureWebpage() throws Exception {
        WebpageContent webpage = new WebpageContent(
                "Spring Boot",
                "https://spring.io/projects/spring-boot",
                "Spring Boot simplifies Java development."
        );

        KnowledgeItem item = new KnowledgeItem(
                webpage.title(),
                webpage.url(),
                webpage.content()
        );

        when(webpageContentExtractor.extract(webpage.url()))
                .thenReturn(webpage);

        when(knowledgeItemService.createKnowledgeItem(
                webpage.title(),
                webpage.url(),
                webpage.content()
        )).thenReturn(item);

        mockMvc.perform(post("/api/v1/capture/webpage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": "https://spring.io/projects/spring-boot"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Spring Boot"))
                .andExpect(jsonPath("$.sourceUrl").value(webpage.url()))
                .andExpect(jsonPath("$.content").value(webpage.content()));

        verify(webpageContentExtractor).extract(webpage.url());

        verify(knowledgeItemService).createKnowledgeItem(
                webpage.title(),
                webpage.url(),
                webpage.content()
        );
    }

    @Test
    void shouldRejectEmptyUrl() throws Exception {
        mockMvc.perform(post("/api/v1/capture/webpage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "url": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request validation failed"));

        verifyNoInteractions(webpageContentExtractor);
        verifyNoInteractions(knowledgeItemService);
    }

    @Test
    void shouldRejectRestrictedUrl() throws Exception {
        String url = "http://localhost:8080";

        when(webpageContentExtractor.extract(url))
                .thenThrow(new WebpageExtractionException(
                        "Local network URLs are not allowed",
                        HttpStatus.BAD_REQUEST
                ));

        mockMvc.perform(post("/api/v1/capture/webpage")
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
                .andExpect(jsonPath("$.path")
                        .value("/api/v1/capture/webpage"));

        verify(webpageContentExtractor).extract(url);
        verifyNoInteractions(knowledgeItemService);
    }

    @Test
    void shouldReturnBadGatewayWhenWebpageIsUnavailable()
            throws Exception {

        String url = "https://example.com";

        when(webpageContentExtractor.extract(url))
                .thenThrow(new WebpageExtractionException(
                        "Unable to resolve webpage hostname",
                        HttpStatus.BAD_GATEWAY
                ));

        mockMvc.perform(post("/api/v1/capture/webpage")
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

    @Test
    void shouldReturnGatewayTimeoutWhenWebpageRequestTimesOut()
            throws Exception {

        String url = "https://example.com";

        when(webpageContentExtractor.extract(url))
                .thenThrow(new WebpageExtractionException(
                        "Webpage request timed out",
                        HttpStatus.GATEWAY_TIMEOUT
                ));

        mockMvc.perform(post("/api/v1/capture/webpage")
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

    @Test
    void shouldReturnUnprocessableContentWhenWebpageIsEmpty()
            throws Exception {

        String url = "https://example.com";

        when(webpageContentExtractor.extract(url))
                .thenThrow(new WebpageExtractionException(
                        "No readable content found on the webpage",
                        HttpStatus.UNPROCESSABLE_CONTENT
                ));

        mockMvc.perform(post("/api/v1/capture/webpage")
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
}
