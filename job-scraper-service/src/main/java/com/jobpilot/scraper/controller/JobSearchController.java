package com.jobpilot.scraper.controller;

import com.jobpilot.scraper.dto.JobImportRequest;
import com.jobpilot.scraper.dto.JobSearchRequest;
import com.jobpilot.scraper.dto.JobUpdateRequest;
import com.jobpilot.scraper.dto.ParsedJsonRequest;
import com.jobpilot.scraper.entity.JobPosting;
import com.jobpilot.scraper.model.TargetCountry;
import com.jobpilot.scraper.service.JobScraperService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/jobs")
@RequiredArgsConstructor
public class JobSearchController {

    private final JobScraperService jobScraperService;

    @GetMapping("/resume-status")
    public ResponseEntity<Map<String, Object>> resumeStatus() {
        return ResponseEntity.ok(jobScraperService.getResumeStatus());
    }

    @GetMapping("/search-stats")
    public ResponseEntity<JobScraperService.SearchStats> searchStats() {
        JobScraperService.SearchStats stats = jobScraperService.getLastSearchStats();
        return stats != null ? ResponseEntity.ok(stats) : ResponseEntity.noContent().build();
    }

    @PostMapping("/search")
    public ResponseEntity<List<JobPosting>> searchJobs(@Valid @RequestBody JobSearchRequest request) {
        return ResponseEntity.ok(jobScraperService.searchAndSave(request));
    }

    @PostMapping("/import")
    public ResponseEntity<JobPosting> importJob(@Valid @RequestBody JobImportRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(jobScraperService.importJob(request));
    }

    @GetMapping("/portals")
    public ResponseEntity<List<TargetCountry.PortalLink>> getPortals(
            @RequestParam(defaultValue = "India") String country,
            @RequestParam(required = false) List<String> techStack) {
        return ResponseEntity.ok(jobScraperService.getPortalLinks(country, techStack));
    }

    @GetMapping
    public ResponseEntity<List<JobPosting>> listJobs(@RequestParam(required = false) String country) {
        return ResponseEntity.ok(jobScraperService.listAll(country));
    }

    @DeleteMapping
    public ResponseEntity<Void> clearJobs() {
        jobScraperService.clearAllJobs();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobPosting> getJob(@PathVariable UUID id) {
        return ResponseEntity.ok(jobScraperService.getById(id));
    }

    @PatchMapping("/{id}/parsed")
    public ResponseEntity<JobPosting> saveParsedJson(@PathVariable UUID id,
                                                     @Valid @RequestBody ParsedJsonRequest request) {
        return ResponseEntity.ok(jobScraperService.updateParsedJson(id, request.parsedJson()));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<JobPosting> updateJob(@PathVariable UUID id,
                                                @RequestBody JobUpdateRequest request) {
        return ResponseEntity.ok(jobScraperService.updateJob(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteJob(@PathVariable UUID id) {
        jobScraperService.deleteJob(id);
        return ResponseEntity.noContent().build();
    }
}
