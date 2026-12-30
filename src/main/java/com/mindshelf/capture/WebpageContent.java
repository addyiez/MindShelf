package com.mindshelf.capture;

// Represents the extracted title, URL and content of a webpage.
public record WebpageContent(
        String title,
        String url,
        String content
) {
}
