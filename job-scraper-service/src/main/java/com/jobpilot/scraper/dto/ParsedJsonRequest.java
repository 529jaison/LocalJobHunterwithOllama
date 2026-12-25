package com.jobpilot.scraper.dto;

import jakarta.validation.constraints.NotBlank;

public record ParsedJsonRequest(
        @NotBlank(message = "parsedJson must not be blank")
        String parsedJson
) {
}
