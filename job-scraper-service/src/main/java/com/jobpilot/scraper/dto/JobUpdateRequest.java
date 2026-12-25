package com.jobpilot.scraper.dto;

import com.jobpilot.scraper.entity.JobStatus;

public record JobUpdateRequest(
        String description,
        String techStack,
        JobStatus status,
        String notes
) {
}
