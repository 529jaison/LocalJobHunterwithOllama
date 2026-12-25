package com.jobpilot.scraper.service;

import com.jobpilot.scraper.client.PublicJobApiClient;
import com.jobpilot.scraper.dto.JobImportRequest;
import com.jobpilot.scraper.dto.JobSearchRequest;
import com.jobpilot.scraper.dto.JobUpdateRequest;
import com.jobpilot.scraper.entity.JobPosting;
import com.jobpilot.scraper.entity.JobStatus;
import com.jobpilot.scraper.exception.ResourceNotFoundException;
import com.jobpilot.scraper.model.TargetCountry;
import com.jobpilot.scraper.repository.JobPostingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobScraperService {

    private static final Pattern COMPANY_SUFFIX_PATTERN = Pattern.compile(
            "\\b(pte\\.?\\s*ltd\\.?|pvt\\.?\\s*ltd\\.?|private\\s+limited|limited|ltd\\.?|inc\\.?|llc|llp|corp\\.?|corporation|sdn\\.?\\s*bhd\\.?)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SALARY_HINT_PATTERN = Pattern.compile(
            "(?:(?:SGD|AED|OMR|AUD|NZD|USD|INR|SAR|QAR)\\s*[0-9][0-9,]*(?:\\.[0-9]+)?(?:\\s*[kK])?(?:\\s*(?:-|to|–)\\s*(?:(?:SGD|AED|OMR|AUD|NZD|USD|INR|SAR|QAR)\\s*)?[0-9][0-9,]*(?:\\.[0-9]+)?(?:\\s*[kK])?)?(?:\\s*(?:/\\s*(?:mo|month|yr|year|annum)|per\\s+(?:month|year|annum)|LPA))?|(?:₹|Rs\\.?\\s*)[0-9][0-9.,]*(?:\\s*(?:-|to|–)\\s*[0-9][0-9.,]*)?\\s*LPA|\\b[0-9]{1,2}\\s*(?:-|to|–)\\s*[0-9]{1,2}\\s*LPA\\b)",
            Pattern.CASE_INSENSITIVE);

    private final PublicJobApiClient publicJobApiClient;
    private final JobPostingRepository repository;
    private final ResumeMatcherService resumeMatcherService;
    private final SponsorshipAndContactExtractor sponsorshipAndContactExtractor;
    private volatile SearchStats lastSearchStats;

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void clearSavedJobsOnLaunch() {
        long count = repository.count();
        if (count > 0) {
            repository.deleteAllInBatch();
            repository.flush();
            log.info("Cleared {} previously saved job posting(s) on application launch.", count);
        }
    }

    @Transactional
    public void clearAllJobs() {
        repository.deleteAllInBatch();
        repository.flush();
        lastSearchStats = null;
    }

    @Transactional
    public List<JobPosting> searchAndSave(JobSearchRequest request) {
        long startNs = System.nanoTime();
        TargetCountry targetCountry = TargetCountry.fromInput(request.country());
        int minScore = request.resolvedMinMatchScore();
        boolean sponsorshipOnly = request.resolvedSponsorshipOnly();
        String resumeText = resumeMatcherService.fetchDefaultResumePlainText();
        boolean outsideIndia = targetCountry != TargetCountry.INDIA;

        // Fetch a wider candidate pool so after >= 80% resume + sponsorship filtering we still have plenty of matches
        int fetchPoolSize = Math.max(request.resolvedLimit() * 4, 40);
        List<JobPosting> fetched = publicJobApiClient.searchJobs(
                request.techStack(),
                targetCountry,
                fetchPoolSize
        );

        // Deduplicate by BOTH canonical applyUrl AND canonical (company + title + country) keeping the richest entry
        Map<String, JobPosting> uniqueCandidates = deduplicateCandidates(fetched);

        List<JobPosting> qualified = new ArrayList<>();
        int rejectedScore = 0;
        int rejectedOutsideIndiaEligibility = 0;

        for (JobPosting candidate : uniqueCandidates.values()) {
            ResumeMatcherService.MatchEvaluation evaluation = resumeMatcherService.evaluateMatch(
                    resumeText,
                    candidate.getTitle(),
                    candidate.getTechStack(),
                    candidate.getDescription(),
                    request.techStack()
            );

            if (evaluation.score() < minScore) {
                rejectedScore++;
                continue;
            }

            SponsorshipAndContactExtractor.EligibilityInfo eligibility =
                    sponsorshipAndContactExtractor.analyze(candidate.getTitle(), candidate.getDescription());
            boolean apiSponsored = Boolean.TRUE.equals(candidate.getSponsorshipAvailable());
            boolean hasSponsorship = !eligibility.explicitlyRestricted()
                    && (eligibility.sponsorshipAvailable() || apiSponsored);

            // Outside India rule:
            // 1. Always reject if explicitly restricted to citizens/locals or explicitly states no sponsorship
            // 2. When sponsorshipOnly=true (default), require positive visa sponsorship; otherwise accept sponsorship OR direct HR email
            if (outsideIndia) {
                if (eligibility.explicitlyRestricted()) {
                    rejectedOutsideIndiaEligibility++;
                    log.debug("Skipped outside-India restricted job '{}' at {}",
                            candidate.getTitle(), candidate.getCompany());
                    continue;
                }
                boolean passesSponsorshipGate = sponsorshipOnly
                        ? hasSponsorship
                        : (hasSponsorship || StringUtils.hasText(eligibility.contactEmail()));
                if (!passesSponsorshipGate) {
                    rejectedOutsideIndiaEligibility++;
                    log.debug("Skipped outside-India job '{}' at {} (no visa sponsorship{})",
                            candidate.getTitle(), candidate.getCompany(),
                            sponsorshipOnly ? "" : " or HR/company email");
                    continue;
                }
            }

            candidate.setMatchScore(evaluation.score());
            candidate.setMatchedCriteria(String.join(", ", evaluation.matchedSkills()));
            candidate.setMissingCriteria(String.join(", ", evaluation.missingSkills()));
            if (!StringUtils.hasText(candidate.getTechStack())) {
                candidate.setTechStack(String.join(", ", evaluation.matchedSkills()));
            }
            if (!StringUtils.hasText(candidate.getSalaryRange())) {
                candidate.setSalaryRange(extractSalaryHint(candidate.getDescription()));
            }
            candidate.setSponsorshipAvailable(hasSponsorship);
            candidate.setContactEmail(eligibility.contactEmail());
            qualified.add(candidate);
        }

        // Replace saved feed strictly with the current live search results for the searched country (empty if 0 found)
        repository.deleteAllInBatch();
        repository.flush();

        List<JobPosting> topMatches = qualified.stream()
                .sorted(Comparator.comparing(
                        (JobPosting j) -> j.getMatchScore() != null ? j.getMatchScore() : 0).reversed())
                .limit(request.resolvedLimit())
                .toList();

        List<JobPosting> savedResults = topMatches.isEmpty()
                ? List.of()
                : repository.saveAll(topMatches);

        long durationMs = (System.nanoTime() - startNs) / 1_000_000L;
        lastSearchStats = new SearchStats(
                targetCountry.label(),
                sponsorshipOnly,
                minScore,
                fetched.size(),
                uniqueCandidates.size(),
                savedResults.size(),
                rejectedScore,
                rejectedOutsideIndiaEligibility,
                durationMs,
                Instant.now().toString()
        );

        log.info("Search [{}] in {}: {} fetched -> {} unique evaluated, {} qualified ({} persisted), {} below {}%, {} outside-India skipped (no sponsorship/email)",
                request.techStack(), targetCountry.label(), fetched.size(), uniqueCandidates.size(), qualified.size(),
                savedResults.size(), rejectedScore, minScore, rejectedOutsideIndiaEligibility);

        return savedResults;
    }

    public SearchStats getLastSearchStats() {
        return lastSearchStats;
    }

    public Map<String, Object> getResumeStatus() {
        return resumeMatcherService.getResumeStatus();
    }

    private Map<String, JobPosting> deduplicateCandidates(List<JobPosting> fetched) {
        Map<String, JobPosting> byUrl = new LinkedHashMap<>();
        Map<String, String> roleKeyToUrlKey = new HashMap<>();

        for (JobPosting posting : fetched) {
            String urlKey = canonicalizeUrl(posting.getApplyUrl());
            if (!StringUtils.hasText(urlKey)) {
                continue;
            }
            String roleKey = canonicalRoleKey(posting);

            JobPosting existingSameUrl = byUrl.get(urlKey);
            if (existingSameUrl != null) {
                if (isRicherPosting(posting, existingSameUrl)) {
                    byUrl.put(urlKey, posting);
                }
                continue;
            }

            String existingUrlForRole = roleKeyToUrlKey.get(roleKey);
            if (existingUrlForRole != null) {
                JobPosting existingSameRole = byUrl.get(existingUrlForRole);
                if (existingSameRole != null && isRicherPosting(posting, existingSameRole)) {
                    byUrl.remove(existingUrlForRole);
                    byUrl.put(urlKey, posting);
                    roleKeyToUrlKey.put(roleKey, urlKey);
                }
                continue;
            }

            byUrl.put(urlKey, posting);
            roleKeyToUrlKey.put(roleKey, urlKey);
        }
        return byUrl;
    }

    private boolean isRicherPosting(JobPosting candidate, JobPosting existing) {
        int candDescLen = candidate.getDescription() != null ? candidate.getDescription().length() : 0;
        int existDescLen = existing.getDescription() != null ? existing.getDescription().length() : 0;
        return candDescLen > existDescLen;
    }

    private String canonicalizeUrl(String url) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        String trimmed = url.trim();
        try {
            URI uri = URI.create(trimmed);
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "") : "";
            String path = uri.getPath() != null ? uri.getPath().replaceAll("/+$", "") : "";
            if (!host.isEmpty()) {
                return host + path;
            }
        } catch (Exception ignored) {
            // fallback below
        }
        return trimmed.toLowerCase(Locale.ROOT).replaceFirst("^https?://(www\\.)?", "").replaceAll("[?#].*$", "").replaceAll("/+$", "");
    }

    private String canonicalRoleKey(JobPosting posting) {
        String cleanCompany = normalizeCompany(posting.getCompany());
        String cleanTitle = normalizeTitle(posting.getTitle());
        String cleanCountry = posting.getCountry() != null ? posting.getCountry().trim().toLowerCase(Locale.ROOT) : "";
        return cleanCompany + "|" + cleanTitle + "|" + cleanCountry;
    }

    private String normalizeCompany(String company) {
        if (!StringUtils.hasText(company)) {
            return "";
        }
        String stripped = COMPANY_SUFFIX_PATTERN.matcher(company).replaceAll(" ");
        return stripped.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private String normalizeTitle(String title) {
        if (!StringUtils.hasText(title)) {
            return "";
        }
        String noParens = title.replaceAll("\\([^)]*\\)", " ");
        return noParens.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9+#]+", " ").trim();
    }

    @Transactional
    public JobPosting importJob(JobImportRequest request) {
        TargetCountry targetCountry = TargetCountry.fromInput(request.country());
        String cleanUrl = request.applyUrl().trim();
        if (cleanUrl.length() > 512) {
            throw new IllegalArgumentException("applyUrl must not exceed 512 characters");
        }

        String description = request.description();
        if (!StringUtils.hasText(description)) {
            description = publicJobApiClient.fetchAndStripHtml(cleanUrl);
        }
        if (!StringUtils.hasText(description)) {
            throw new IllegalArgumentException(
                    "Could not fetch job description automatically from URL. Please paste the job description directly.");
        }

        String finalDescription = description.trim();
        SponsorshipAndContactExtractor.EligibilityInfo eligibility =
                sponsorshipAndContactExtractor.analyze(request.title(), finalDescription);

        Integer matchScore = null;
        String matchedCriteria = null;
        String missingCriteria = null;
        try {
            String resumeText = resumeMatcherService.fetchDefaultResumePlainText();
            ResumeMatcherService.MatchEvaluation eval = resumeMatcherService.evaluateMatch(
                    resumeText,
                    request.title(),
                    request.techStack(),
                    finalDescription,
                    List.of()
            );
            matchScore = eval.score();
            matchedCriteria = String.join(", ", eval.matchedSkills());
            missingCriteria = String.join(", ", eval.missingSkills());
        } catch (Exception ignored) {
            // Allow manual import even if no resume file is found
        }

        Integer finalMatchScore = matchScore;
        String finalMatchedCriteria = matchedCriteria;
        String finalMissingCriteria = missingCriteria;
        String finalSalaryHint = extractSalaryHint(finalDescription);
        return repository.findByApplyUrl(cleanUrl)
                .map(existing -> {
                    existing.setTitle(request.title().trim());
                    existing.setCompany(request.company().trim());
                    existing.setLocation(StringUtils.hasText(request.location()) ? request.location().trim() : targetCountry.label());
                    existing.setCountry(targetCountry.label());
                    existing.setTechStack(request.techStack());
                    existing.setSource(request.source().trim().toUpperCase(Locale.ROOT));
                    existing.setDescription(finalDescription);
                    existing.setMatchScore(finalMatchScore);
                    existing.setMatchedCriteria(finalMatchedCriteria);
                    existing.setMissingCriteria(finalMissingCriteria);
                    existing.setSalaryRange(finalSalaryHint);
                    existing.setSponsorshipAvailable(eligibility.sponsorshipAvailable());
                    existing.setContactEmail(eligibility.contactEmail());
                    return repository.save(existing);
                })
                .orElseGet(() -> repository.save(JobPosting.builder()
                        .title(request.title().trim())
                        .company(request.company().trim())
                        .location(StringUtils.hasText(request.location()) ? request.location().trim() : targetCountry.label())
                        .country(targetCountry.label())
                        .techStack(request.techStack())
                        .applyUrl(cleanUrl)
                        .source(request.source().trim().toUpperCase(Locale.ROOT))
                        .description(finalDescription)
                        .status(JobStatus.SAVED)
                        .matchScore(finalMatchScore)
                        .matchedCriteria(finalMatchedCriteria)
                        .missingCriteria(finalMissingCriteria)
                        .salaryRange(finalSalaryHint)
                        .sponsorshipAvailable(eligibility.sponsorshipAvailable())
                        .contactEmail(eligibility.contactEmail())
                        .build()));
    }

    public List<TargetCountry.PortalLink> getPortalLinks(String country, List<String> techStack) {
        TargetCountry targetCountry = TargetCountry.fromInput(country);
        return targetCountry.buildPortalLinks(techStack);
    }

    @Transactional(readOnly = true)
    public List<JobPosting> listAll(String country) {
        List<JobPosting> all = repository.findAllByOrderByCreatedAtDesc();
        if (!StringUtils.hasText(country)) {
            return all;
        }
        TargetCountry targetCountry = TargetCountry.fromInput(country);
        return all.stream()
                .filter(job -> targetCountry.label().equalsIgnoreCase(job.getCountry()))
                .toList();
    }

    @Transactional(readOnly = true)
    public JobPosting getById(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job posting not found with id: " + id));
    }

    @Transactional
    public JobPosting updateParsedJson(UUID id, String parsedJson) {
        JobPosting job = getById(id);
        job.setParsedJson(parsedJson);
        return repository.save(job);
    }

    @Transactional
    public JobPosting updateJob(UUID id, JobUpdateRequest request) {
        JobPosting job = getById(id);
        if (StringUtils.hasText(request.description())) {
            String trimmed = request.description().trim();
            if (!trimmed.equals(job.getDescription())) {
                job.setDescription(trimmed);
                job.setParsedJson(null);
                SponsorshipAndContactExtractor.EligibilityInfo eligibility =
                        sponsorshipAndContactExtractor.analyze(job.getTitle(), trimmed);
                job.setSponsorshipAvailable(eligibility.sponsorshipAvailable());
                job.setContactEmail(eligibility.contactEmail());
                if (!StringUtils.hasText(job.getSalaryRange())) {
                    job.setSalaryRange(extractSalaryHint(trimmed));
                }
                try {
                    String resumeText = resumeMatcherService.fetchDefaultResumePlainText();
                    ResumeMatcherService.MatchEvaluation eval = resumeMatcherService.evaluateMatch(
                            resumeText, job.getTitle(), job.getTechStack(), trimmed, List.of());
                    job.setMatchScore(eval.score());
                    job.setMatchedCriteria(String.join(", ", eval.matchedSkills()));
                    job.setMissingCriteria(String.join(", ", eval.missingSkills()));
                } catch (Exception ignored) {
                    // keep existing score if resume file unavailable
                }
            }
        }
        if (request.techStack() != null) {
            job.setTechStack(request.techStack().trim());
        }
        if (request.status() != null) {
            job.setStatus(request.status());
        }
        if (request.notes() != null) {
            job.setNotes(request.notes().trim());
        }
        return repository.save(job);
    }

    private String extractSalaryHint(String description) {
        if (!StringUtils.hasText(description)) {
            return null;
        }
        Matcher m = SALARY_HINT_PATTERN.matcher(description);
        if (m.find()) {
            String hit = m.group().replaceAll("\\s+", " ").trim();
            return hit.length() <= 120 ? hit : hit.substring(0, 120);
        }
        return null;
    }

    @Transactional
    public void deleteJob(UUID id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Job posting not found with id: " + id);
        }
        repository.deleteById(id);
    }

    public record SearchStats(
            String country,
            boolean sponsorshipOnly,
            int minMatchScore,
            int fetched,
            int uniqueEvaluated,
            int qualified,
            int rejectedBelowScore,
            int rejectedOutsideIndia,
            long durationMs,
            String searchedAt
    ) {
    }
}
