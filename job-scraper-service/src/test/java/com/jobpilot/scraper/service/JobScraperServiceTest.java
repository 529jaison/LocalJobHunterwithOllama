package com.jobpilot.scraper.service;

import com.jobpilot.scraper.client.PublicJobApiClient;
import com.jobpilot.scraper.dto.JobSearchRequest;
import com.jobpilot.scraper.entity.JobPosting;
import com.jobpilot.scraper.model.TargetCountry;
import com.jobpilot.scraper.repository.JobPostingRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobScraperServiceTest {

    @Mock
    private PublicJobApiClient publicJobApiClient;

    @Mock
    private JobPostingRepository repository;

    @Mock
    private ResumeMatcherService resumeMatcherService;

    @Test
    void deduplicatesByCanonicalUrlAndCompanyTitleKeepingRicherJd() {
        SponsorshipAndContactExtractor extractor = new SponsorshipAndContactExtractor();
        JobScraperService service = new JobScraperService(
                publicJobApiClient, repository, resumeMatcherService, extractor);

        JobPosting duplicateShort = JobPosting.builder()
                .title("Senior Java Developer")
                .company("Persol APAC")
                .location("Singapore")
                .country("Singapore")
                .techStack("Java, Spring Boot")
                .description("Short summary mentioning visa sponsorship and Java Spring Boot.")
                .applyUrl("https://www.example-jobs.sg/jobs/java-123/?utm_source=feed")
                .source("LINKEDIN")
                .build();

        JobPosting duplicateSameRoleDifferentPortal = JobPosting.builder()
                .title("Senior Java Developer (Singapore)")
                .company("PERSOL APAC PTE. LTD.")
                .location("Singapore")
                .country("Singapore")
                .techStack("Java, Spring Boot, Microservices")
                .description("Full job description with visa sponsorship provided, Java 17, Spring Boot 3, Microservices, Kafka, MySQL, and Kubernetes architecture details.")
                .applyUrl("https://mycareersfuture.gov.sg/job/java-456")
                .source("MYCAREERSFUTURE")
                .build();

        JobPosting duplicateExactUrlNormalized = JobPosting.builder()
                .title("Senior Java Developer")
                .company("Persol APAC")
                .location("Singapore")
                .country("Singapore")
                .techStack("Java")
                .description("Another URL duplicate mentioning visa sponsorship.")
                .applyUrl("http://example-jobs.sg/jobs/java-123")
                .source("JOBICY")
                .build();

        when(resumeMatcherService.fetchDefaultResumePlainText()).thenReturn("Java Spring Boot Microservices");
        when(publicJobApiClient.searchJobs(anyList(), any(TargetCountry.class), anyInt()))
                .thenReturn(List.of(duplicateShort, duplicateSameRoleDifferentPortal, duplicateExactUrlNormalized));
        when(resumeMatcherService.evaluateMatch(any(), any(), any(), any(), anyList()))
                .thenReturn(new ResumeMatcherService.MatchEvaluation(92, List.of("Java", "Spring Boot"), List.of()));
        when(repository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        List<JobPosting> results = service.searchAndSave(
                new JobSearchRequest(List.of("Java", "Spring Boot"), "Singapore", 10, 80));

        assertEquals(1, results.size());
        assertEquals("MYCAREERSFUTURE", results.get(0).getSource());
    }

    @Test
    void outsideIndiaRejectsNoSponsorshipWhenSponsorshipOnlyEnabledAndRejectsRestrictedNationals() {
        SponsorshipAndContactExtractor extractor = new SponsorshipAndContactExtractor();
        JobScraperService service = new JobScraperService(
                publicJobApiClient, repository, resumeMatcherService, extractor);

        JobPosting restrictedWithEmail = JobPosting.builder()
                .title("Senior Java Developer")
                .company("Local Corp")
                .location("Muscat, Oman")
                .country("Muscat")
                .techStack("Java, Spring Boot")
                .description("Omani nationals only. Send CV to hr@localcorp.om.")
                .applyUrl("https://example.om/jobs/1")
                .source("LINKEDIN")
                .build();

        JobPosting hrEmailOnlyNoSponsor = JobPosting.builder()
                .title("Senior Java Developer")
                .company("Gulf Tech")
                .location("Muscat, Oman")
                .country("Muscat")
                .techStack("Java, Spring Boot")
                .description("Send CV to hr@gulftech.om for Senior Java Microservices role.")
                .applyUrl("https://example.om/jobs/2")
                .source("LINKEDIN")
                .build();

        JobPosting sponsoredRole = JobPosting.builder()
                .title("Principal Java Engineer")
                .company("Global Cloud")
                .location("Muscat, Oman")
                .country("Muscat")
                .techStack("Java, Spring Boot, Microservices")
                .description("Visa sponsorship and relocation assistance available for Java Microservices Architect.")
                .applyUrl("https://example.om/jobs/3")
                .source("LINKEDIN")
                .build();

        when(resumeMatcherService.fetchDefaultResumePlainText()).thenReturn("Java Spring Boot Microservices");
        when(publicJobApiClient.searchJobs(anyList(), any(TargetCountry.class), anyInt()))
                .thenReturn(List.of(restrictedWithEmail, hrEmailOnlyNoSponsor, sponsoredRole));
        when(resumeMatcherService.evaluateMatch(any(), any(), any(), any(), anyList()))
                .thenReturn(new ResumeMatcherService.MatchEvaluation(90, List.of("Java", "Spring Boot"), List.of()));
        when(repository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        List<JobPosting> strictResults = service.searchAndSave(
                new JobSearchRequest(List.of("Java", "Spring Boot"), "Muscat", 10, 80, true));

        assertEquals(1, strictResults.size());
        assertEquals("Global Cloud", strictResults.get(0).getCompany());

        List<JobPosting> emailOrSponsorResults = service.searchAndSave(
                new JobSearchRequest(List.of("Java", "Spring Boot"), "Muscat", 10, 80, false));

        assertEquals(2, emailOrSponsorResults.size());
    }
}
