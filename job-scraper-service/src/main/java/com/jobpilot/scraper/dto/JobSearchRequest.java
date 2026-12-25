package com.jobpilot.scraper.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record JobSearchRequest(
        @NotEmpty(message = "techStack must contain at least one keyword")
        List<String> techStack,
        String country,
        @Min(value = 1, message = "limit must be at least 1")
        @Max(value = 100, message = "limit must not exceed 100")
        Integer limit,
        @Min(value = 0, message = "minMatchScore must be between 0 and 100")
        @Max(value = 100, message = "minMatchScore must be between 0 and 100")
        Integer minMatchScore,
        Boolean sponsorshipOnly
) {
    public JobSearchRequest(List<String> techStack, String country, Integer limit, Integer minMatchScore) {
        this(techStack, country, limit, minMatchScore, Boolean.TRUE);
    }

    public int resolvedLimit() {
        return limit == null ? 20 : limit;
    }

    public int resolvedMinMatchScore() {
        return minMatchScore == null ? 80 : minMatchScore;
    }

    public boolean resolvedSponsorshipOnly() {
        return sponsorshipOnly == null || sponsorshipOnly;
    }
}
