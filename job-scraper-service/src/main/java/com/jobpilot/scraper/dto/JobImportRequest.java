package com.jobpilot.scraper.dto;

import jakarta.validation.constraints.NotBlank;

public record JobImportRequest(
        @NotBlank(message = "title must not be blank")
        String title,
        @NotBlank(message = "company must not be blank")
        String company,
        String location,
        @NotBlank(message = "country must not be blank")
        String country,
        String techStack,
        @NotBlank(message = "applyUrl must not be blank")
        String applyUrl,
        @NotBlank(message = "source must not be blank")
        String source,
        String description
) {
}
