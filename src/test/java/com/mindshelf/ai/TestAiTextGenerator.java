package com.mindshelf.ai;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test")
public class TestAiTextGenerator implements AiTextGenerator {

    @Override
    public String generateText(String prompt) {
        return "Test summary generated successfully.";
    }
}
