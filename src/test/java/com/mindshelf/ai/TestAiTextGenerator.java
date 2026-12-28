package com.mindshelf.ai;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

// Provides deterministic AI responses during application testing.
@Component
@Profile("test")
public class TestAiTextGenerator implements AiTextGenerator {

    // Returns a fixed response without calling an external AI provider.
    @Override
    public String generateText(String prompt) {

        return "Test summary generated successfully.";
    }
}