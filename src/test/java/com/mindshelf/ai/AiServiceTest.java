package com.mindshelf.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Verifies AI text generation without calling external AI providers.
@ExtendWith(MockitoExtension.class)
class AiServiceTest {

    @Mock
    private ChatClient.Builder chatClientBuilder;

    @Mock
    private ChatClient chatClient;

    @Mock
    private ChatClient.ChatClientRequestSpec requestSpec;

    @Mock
    private ChatClient.CallResponseSpec responseSpec;

    private AiService aiService;

    // Initializes the AI service with a mocked chat client.
    @BeforeEach
    void setUp() {

        when(chatClientBuilder.build())
                .thenReturn(chatClient);

        aiService = new AiService(chatClientBuilder);
    }

    // Verifies successful text generation using the supplied prompt.
    @Test
    void shouldGenerateTextSuccessfully() {

        String prompt =
                "Explain Java Spring Boot in simple terms.";

        String expectedResponse =
                "Spring Boot simplifies Java application development.";

        when(chatClient.prompt())
                .thenReturn(requestSpec);

        when(requestSpec.user(prompt))
                .thenReturn(requestSpec);

        when(requestSpec.call())
                .thenReturn(responseSpec);

        when(responseSpec.content())
                .thenReturn(expectedResponse);

        String actualResponse =
                aiService.generateText(prompt);

        assertEquals(expectedResponse, actualResponse);

        verify(chatClient).prompt();

        verify(requestSpec).user(prompt);

        verify(requestSpec).call();

        verify(responseSpec).content();
    }
}