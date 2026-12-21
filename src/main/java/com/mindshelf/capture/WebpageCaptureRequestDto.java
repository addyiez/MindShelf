package com.mindshelf.capture;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WebpageCaptureRequestDto(

        @NotBlank(message = "Webpage URL is required")
        @Size(max = 2048, message = "URL cannot exceed 2048 characters")
        String url

) {
}
