package com.mindshelf.ai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.client.ChatClient;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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

    @BeforeEach
    void setUp() {
        when(chatClientBuilder.build()).thenReturn(chatClient);
        aiService = new AiService(chatClientBuilder);
    }

    @Test
    void shouldGenerateTextSuccessfully() {
        // Arrange
        String prompt = "Explain Java Spring Boot in simple terms.";
        String expectedResponse = "Spring Boot simplifies Java application development.";

        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.user(prompt)).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(responseSpec);
        when(responseSpec.content()).thenReturn(expectedResponse);

        // Act
        String actualResponse = aiService.generateText(prompt);

        // Assert
        assertEquals(expectedResponse, actualResponse);
        verify(chatClient).prompt();
        verify(requestSpec).user(prompt);
        verify(requestSpec).call();
        verify(responseSpec).content();
    }
}
