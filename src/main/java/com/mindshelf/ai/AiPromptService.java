package com.mindshelf.ai;

import org.springframework.stereotype.Service;

@Service
public class AiPromptService {

    public String buildSummaryPrompt(String title, String content) {
        return """
                You are an expert knowledge assistant.

                Create a concise, informative summary of the following content.

                Requirements:
                - Capture the main ideas and important information.
                - Preserve important technical terms and facts.
                - Use clear, simple language.
                - Avoid unnecessary introductions.
                - Use bullet points where appropriate.
                - Do not invent information.
                - Keep the summary concise and useful.

                Title:
                %s

                Content:
                %s

                Summary:
                """.formatted(title, content);
    }
}
