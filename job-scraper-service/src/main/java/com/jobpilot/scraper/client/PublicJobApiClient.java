package com.jobpilot.scraper.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.jobpilot.scraper.entity.JobPosting;
import com.jobpilot.scraper.model.TargetCountry;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Component
public class PublicJobApiClient {

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";
    private static final long MIN_SCRAPE_INTERVAL_MS = 300L;
    private static final int MIN_FULL_JD_LENGTH = 180;
    private static final List<String> NON_MATCHING_TITLE_STACKS = List.of(
            ".net", "c#", "asp.net", "php", "laravel", "ruby", "rails",
            "ios ", "swift", "flutter", "sap", "s/4hana", "abap", "salesforce", "servicenow", "workday", "cobol",
            "project manager", "project management", "program manager", "scrum master",
            "business analyst", "functional lead", "functional consultant"
    );

    private final RestClient restClient;
    private final String arbeitnowUrl;
    private final String remotiveUrl;
    private final String myCareersFutureUrl;
    private final String linkedInGuestSearchUrl;
    private final String himalayasUrl;
    private final String jobicyUrl;
    private final String workingNomadsUrl;
    private final AtomicLong lastHtmlFetchEpochMs = new AtomicLong(0L);
    private final ExecutorService fetchExecutor = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "job-portal-fetcher");
        t.setDaemon(true);
        return t;
    });

    public PublicJobApiClient(
            @Value("${app.scraper.arbeitnow-url:https://www.arbeitnow.com/api/job-board-api}") String arbeitnowUrl,
            @Value("${app.scraper.remotive-url:https://remotive.com/api/remote-jobs}") String remotiveUrl,
            @Value("${app.scraper.mycareersfuture-url:https://api.mycareersfuture.gov.sg/v2/jobs}") String myCareersFutureUrl,
            @Value("${app.scraper.linkedin-guest-url:https://www.linkedin.com/jobs-guest/jobs/api/seeMoreJobPostings/search}") String linkedInGuestSearchUrl,
            @Value("${app.scraper.himalayas-url:https://himalayas.app/jobs/api}") String himalayasUrl,
            @Value("${app.scraper.jobicy-url:https://jobicy.com/api/v2/remote-jobs}") String jobicyUrl,
            @Value("${app.scraper.workingnomads-url:https://www.workingnomads.com/api/exposed_jobs/}") String workingNomadsUrl) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(6))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.USER_AGENT, USER_AGENT)
                .defaultHeader(HttpHeaders.ACCEPT_LANGUAGE, "en-US,en;q=0.9")
                .build();
        this.arbeitnowUrl = arbeitnowUrl;
        this.remotiveUrl = remotiveUrl;
        this.myCareersFutureUrl = myCareersFutureUrl;
        this.linkedInGuestSearchUrl = linkedInGuestSearchUrl;
        this.himalayasUrl = himalayasUrl;
        this.jobicyUrl = jobicyUrl;
        this.workingNomadsUrl = workingNomadsUrl;
    }

    public List<JobPosting> searchJobs(List<String> techStack, TargetCountry targetCountry, int fetchPoolSize) {
        List<String> normalizedKeywords = techStack == null ? List.of() : techStack.stream()
                .filter(StringUtils::hasText)
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .toList();

        String searchPhrase = normalizedKeywords.isEmpty()
                ? "Java"
                : String.join(" ", normalizedKeywords.stream().limit(3).toList());

        // Fetch all regional & global portals concurrently for speed and resilience
        List<CompletableFuture<List<JobPosting>>> futures = new ArrayList<>();
        futures.add(CompletableFuture.supplyAsync(
                () -> fetchFromLinkedInWithFullDescriptions(searchPhrase, targetCountry, Math.min(fetchPoolSize, 18), normalizedKeywords),
                fetchExecutor));
        if (targetCountry == TargetCountry.SINGAPORE) {
            futures.add(CompletableFuture.supplyAsync(
                    () -> fetchFromMyCareersFuture(searchPhrase),
                    fetchExecutor));
        }
        futures.add(CompletableFuture.supplyAsync(() -> fetchFromHimalayas(targetCountry), fetchExecutor));
        futures.add(CompletableFuture.supplyAsync(() -> fetchFromJobicy(searchPhrase, targetCountry), fetchExecutor));
        futures.add(CompletableFuture.supplyAsync(() -> fetchFromRemotive(searchPhrase, targetCountry), fetchExecutor));
        futures.add(CompletableFuture.supplyAsync(() -> fetchFromWorkingNomads(targetCountry), fetchExecutor));

        List<JobPosting> combined = new ArrayList<>();
        for (CompletableFuture<List<JobPosting>> future : futures) {
            try {
                combined.addAll(future.join());
            } catch (Exception ex) {
                log.debug("Portal fetch future completed with warning: {}", ex.getMessage());
            }
        }

        // Fallback to Arbeitnow only if pool is still small
        if (combined.size() < fetchPoolSize) {
            combined.addAll(fetchFromArbeitnow(targetCountry));
        }

        return combined.stream()
                .filter(job -> matchesTechStack(job, normalizedKeywords))
                .filter(job -> matchesTargetCountry(job, targetCountry))
                .filter(job -> StringUtils.hasText(job.getDescription()) && job.getDescription().length() >= MIN_FULL_JD_LENGTH)
                .toList();
    }

    /**
     * Fetches a non-gated public job detail page with polite headers and rate limiting, returning clean readable text.
     */
    public String fetchAndStripHtml(String pageUrl) {
        if (!StringUtils.hasText(pageUrl)) {
            return "";
        }
        enforcePoliteRateLimit();
        try {
            Document doc = Jsoup.connect(pageUrl)
                    .userAgent(USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .timeout(12_000)
                    .followRedirects(true)
                    .get();

            Element specificJd = doc.selectFirst(
                    "div.show-more-less-html__markup, div.description__text, [data-testid='jobsearch-JobComponent-description'], main");
            if (specificJd != null) {
                return formatHtmlToReadableText(specificJd.html());
            }
            doc.select("script, style, nav, footer, header, noscript").remove();
            return doc.body() != null ? formatHtmlToReadableText(doc.body().html()) : "";
        } catch (IOException ex) {
            log.warn("Could not fetch full HTML from {}: {}", pageUrl, ex.getMessage());
            return "";
        }
    }

    public String stripHtml(String rawHtml) {
        return formatHtmlToReadableText(rawHtml);
    }

    private List<JobPosting> fetchFromLinkedInWithFullDescriptions(
            String searchPhrase, TargetCountry targetCountry, int maxCards, List<String> normalizedKeywords) {
        List<JobPosting> jobs = new ArrayList<>();
        Set<String> seenCardUrls = new LinkedHashSet<>();

        List<String> queries = new ArrayList<>();
        queries.add(searchPhrase);
        if (normalizedKeywords != null && normalizedKeywords.size() > 1) {
            String primaryKw = normalizedKeywords.get(0);
            if (StringUtils.hasText(primaryKw) && !primaryKw.equalsIgnoreCase(searchPhrase)) {
                queries.add(primaryKw);
            }
        }

        int inspected = 0;
        for (int qIdx = 0; qIdx < queries.size() && inspected < maxCards; qIdx++) {
            // Only broaden to primary keyword if multi-keyword search returned very few candidate cards
            if (qIdx > 0 && inspected >= 8) {
                break;
            }
            String currentQuery = queries.get(qIdx);
            try {
                String uri = linkedInGuestSearchUrl
                        + "?keywords=" + URLEncoder.encode(currentQuery, StandardCharsets.UTF_8)
                        + "&location=" + URLEncoder.encode(targetCountry.linkedInLocation(), StandardCharsets.UTF_8)
                        + "&f_TPR=r2592000";

                String html = restClient.get()
                        .uri(uri)
                        .header(HttpHeaders.ACCEPT, "text/html")
                        .retrieve()
                        .body(String.class);

                if (!StringUtils.hasText(html)) {
                    continue;
                }
                Document doc = Jsoup.parse(html);
                Elements cards = doc.select("div.base-search-card");
                for (Element card : cards) {
                    if (inspected >= maxCards) {
                        break;
                    }
                    Element linkEl = card.selectFirst("a.base-card__full-link");
                    Element titleEl = card.selectFirst("h3.base-search-card__title");
                    Element companyEl = card.selectFirst("h4.base-search-card__subtitle");
                    Element locEl = card.selectFirst("span.job-search-card__location");

                    if (linkEl == null || titleEl == null) {
                        continue;
                    }
                    String cleanUrl = stripQueryParams(linkEl.attr("href"));
                    if (!StringUtils.hasText(cleanUrl) || cleanUrl.length() > 512 || !seenCardUrls.add(cleanUrl)) {
                        continue;
                    }

                    String title = normalizeInlineWhitespace(titleEl.text());
                    String company = companyEl != null ? normalizeInlineWhitespace(companyEl.text()) : "Unknown";
                    String location = locEl != null ? normalizeInlineWhitespace(locEl.text()) : "";

                    // Skip cards whose location doesn't match target country or whose title belongs to an unrelated domain
                    if (!targetCountry.matchesText(location) || isObviousTitleMismatch(title, normalizedKeywords)) {
                        continue;
                    }

                    inspected++;

                    // Always fetch the full job description from the public LinkedIn view page
                    String fullDescription = fetchLinkedInViewDescription(cleanUrl);
                    if (!StringUtils.hasText(fullDescription) || fullDescription.length() < MIN_FULL_JD_LENGTH) {
                        continue;
                    }

                    jobs.add(JobPosting.builder()
                            .title(truncate(title, 300))
                            .company(truncate(defaultIfBlank(company, "Unknown"), 200))
                            .location(truncate(location, 200))
                            .country(targetCountry.label())
                            .techStack("")
                            .description(fullDescription)
                            .applyUrl(cleanUrl)
                            .source("LINKEDIN")
                            .build());
                }
            } catch (Exception ex) {
                log.warn("LinkedIn guest search [{}] failed for {}: {}", currentQuery, targetCountry.label(), ex.getMessage());
            }
        }
        return jobs;
    }

    private boolean isObviousTitleMismatch(String title, List<String> keywords) {
        if (!StringUtils.hasText(title) || keywords == null || keywords.isEmpty()) {
            return false;
        }
        String titleLower = title.toLowerCase(Locale.ROOT);
        for (String banned : NON_MATCHING_TITLE_STACKS) {
            boolean requestedByUser = keywords.stream().anyMatch(k -> k.contains(banned.trim()));
            if (!requestedByUser && titleLower.contains(banned)) {
                return true;
            }
        }
        return false;
    }

    private String fetchLinkedInViewDescription(String viewUrl) {
        enforcePoliteRateLimit();
        try {
            String html = restClient.get()
                    .uri(viewUrl)
                    .header(HttpHeaders.ACCEPT, "text/html,application/xhtml+xml")
                    .retrieve()
                    .body(String.class);
            if (!StringUtils.hasText(html)) {
                return "";
            }
            Document doc = Jsoup.parse(html);
            Element descEl = doc.selectFirst("div.show-more-less-html__markup, div.description__text");
            if (descEl == null) {
                return "";
            }
            return formatHtmlToReadableText(descEl.html());
        } catch (Exception ex) {
            log.debug("LinkedIn view fetch skipped for {}: {}", viewUrl, ex.getMessage());
            return "";
        }
    }

    private List<JobPosting> fetchFromMyCareersFuture(String searchPhrase) {
        List<JobPosting> jobs = new ArrayList<>();
        try {
            String uri = myCareersFutureUrl
                    + "?search=" + URLEncoder.encode(searchPhrase, StandardCharsets.UTF_8)
                    + "&limit=40";
            JsonNode root = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.has("results") || !root.get("results").isArray()) {
                return jobs;
            }
            for (JsonNode item : root.get("results")) {
                String uuid = text(item, "uuid");
                String jobPostUrl = item.path("metadata").path("jobPostUrl").asText("");
                String applyUrl = StringUtils.hasText(jobPostUrl)
                        ? jobPostUrl
                        : (StringUtils.hasText(uuid) ? "https://www.mycareersfuture.gov.sg/job/" + uuid : "");
                if (!StringUtils.hasText(applyUrl) || applyUrl.length() > 512) {
                    continue;
                }
                String title = text(item, "title");
                String company = defaultIfBlank(item.path("postedCompany").path("name").asText("").trim(), "Singapore Employer");
                String description = formatHtmlToReadableText(text(item, "description"));
                String skills = extractSkillsArray(item.get("skills"));
                String salaryRange = extractMyCareersFutureSalary(item.path("salary"));

                if (StringUtils.hasText(description)) {
                    jobs.add(JobPosting.builder()
                            .title(truncate(title, 300))
                            .company(truncate(company, 200))
                            .location("Singapore")
                            .country("Singapore")
                            .techStack(truncate(skills, 1000))
                            .salaryRange(truncate(salaryRange, 120))
                            .description(description)
                            .applyUrl(applyUrl)
                            .source("MYCAREERSFUTURE")
                            .build());
                }
            }
        } catch (Exception ex) {
            log.warn("MyCareersFuture API fetch failed: {}", ex.getMessage());
        }
        return jobs;
    }

    private List<JobPosting> fetchFromHimalayas(TargetCountry targetCountry) {
        List<JobPosting> jobs = new ArrayList<>();
        try {
            String uri = himalayasUrl + "?limit=50";
            JsonNode root = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.has("jobs") || !root.get("jobs").isArray()) {
                return jobs;
            }
            for (JsonNode item : root.get("jobs")) {
                String locations = extractStringArray(item.get("locationRestrictions"));
                if (!targetCountry.matchesText(locations)) {
                    continue;
                }
                String applyUrl = defaultIfBlank(text(item, "guid"), text(item, "applicationLink"));
                if (!StringUtils.hasText(applyUrl) || applyUrl.length() > 512) {
                    continue;
                }
                String title = text(item, "title");
                String company = defaultIfBlank(text(item, "companyName"), "Unknown");
                String categories = extractStringArray(item.get("categories"));
                String description = formatHtmlToReadableText(text(item, "description"));

                if (StringUtils.hasText(description)) {
                    jobs.add(JobPosting.builder()
                            .title(truncate(title, 300))
                            .company(truncate(company, 200))
                            .location(truncate(defaultIfBlank(locations, targetCountry.label()), 200))
                            .country(targetCountry.label())
                            .techStack(truncate(categories, 1000))
                            .description(description)
                            .applyUrl(applyUrl)
                            .source("HIMALAYAS")
                            .build());
                }
            }
        } catch (Exception ex) {
            log.warn("Himalayas API fetch failed: {}", ex.getMessage());
        }
        return jobs;
    }

    private List<JobPosting> fetchFromJobicy(String searchPhrase, TargetCountry targetCountry) {
        List<JobPosting> jobs = new ArrayList<>();
        try {
            String firstTag = searchPhrase.split("\\s+")[0];
            String uri = jobicyUrl
                    + "?count=50&tag=" + URLEncoder.encode(firstTag, StandardCharsets.UTF_8);
            JsonNode root = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.has("jobs") || !root.get("jobs").isArray()) {
                return jobs;
            }
            for (JsonNode item : root.get("jobs")) {
                String geo = text(item, "jobGeo");
                if (!targetCountry.matchesText(geo)) {
                    continue;
                }
                String applyUrl = text(item, "url");
                if (!StringUtils.hasText(applyUrl) || applyUrl.length() > 512) {
                    continue;
                }
                String title = text(item, "jobTitle");
                String company = defaultIfBlank(text(item, "companyName"), "Unknown");
                String industry = extractStringArray(item.get("jobIndustry"));
                String description = formatHtmlToReadableText(text(item, "jobDescription"));

                if (StringUtils.hasText(description)) {
                    jobs.add(JobPosting.builder()
                            .title(truncate(title, 300))
                            .company(truncate(company, 200))
                            .location(truncate(defaultIfBlank(geo, targetCountry.label()), 200))
                            .country(targetCountry.label())
                            .techStack(truncate(industry, 1000))
                            .description(description)
                            .applyUrl(applyUrl)
                            .source("JOBICY")
                            .build());
                }
            }
        } catch (Exception ex) {
            log.warn("Jobicy API fetch failed: {}", ex.getMessage());
        }
        return jobs;
    }

    private List<JobPosting> fetchFromWorkingNomads(TargetCountry targetCountry) {
        List<JobPosting> jobs = new ArrayList<>();
        try {
            JsonNode root = restClient.get()
                    .uri(workingNomadsUrl)
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.isArray()) {
                return jobs;
            }
            for (JsonNode item : root) {
                String location = text(item, "location");
                if (!targetCountry.matchesText(location)) {
                    continue;
                }
                String applyUrl = text(item, "url");
                if (!StringUtils.hasText(applyUrl) || applyUrl.length() > 512) {
                    continue;
                }
                String title = text(item, "title");
                String company = defaultIfBlank(text(item, "company_name"), "Unknown");
                String tags = text(item, "tags");
                String description = formatHtmlToReadableText(text(item, "description"));

                if (StringUtils.hasText(description)) {
                    jobs.add(JobPosting.builder()
                            .title(truncate(title, 300))
                            .company(truncate(company, 200))
                            .location(truncate(location, 200))
                            .country(targetCountry.label())
                            .techStack(truncate(tags, 1000))
                            .description(description)
                            .applyUrl(applyUrl)
                            .source("WORKINGNOMADS")
                            .build());
                }
            }
        } catch (Exception ex) {
            log.warn("WorkingNomads API fetch failed: {}", ex.getMessage());
        }
        return jobs;
    }

    private List<JobPosting> fetchFromRemotive(String searchPhrase, TargetCountry targetCountry) {
        List<JobPosting> jobs = new ArrayList<>();
        try {
            String uri = remotiveUrl
                    + "?search=" + URLEncoder.encode(searchPhrase, StandardCharsets.UTF_8)
                    + "&limit=40";
            JsonNode root = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.has("jobs") || !root.get("jobs").isArray()) {
                return jobs;
            }
            for (JsonNode item : root.get("jobs")) {
                String applyUrl = text(item, "url");
                if (!StringUtils.hasText(applyUrl) || applyUrl.length() > 512) {
                    continue;
                }
                String location = text(item, "candidate_required_location");
                if (!targetCountry.matchesText(location)) {
                    continue;
                }
                String title = text(item, "title");
                String company = defaultIfBlank(text(item, "company_name"), "Unknown");
                String tags = extractStringArray(item.get("tags"));
                String description = formatHtmlToReadableText(text(item, "description"));

                if (StringUtils.hasText(description)) {
                    jobs.add(JobPosting.builder()
                            .title(truncate(title, 300))
                            .company(truncate(company, 200))
                            .location(truncate(location, 200))
                            .country(targetCountry.label())
                            .techStack(truncate(tags, 1000))
                            .description(description)
                            .applyUrl(applyUrl)
                            .source("REMOTIVE")
                            .build());
                }
            }
        } catch (Exception ex) {
            log.warn("Remotive API fetch failed: {}", ex.getMessage());
        }
        return jobs;
    }

    private List<JobPosting> fetchFromArbeitnow(TargetCountry targetCountry) {
        List<JobPosting> jobs = new ArrayList<>();
        try {
            JsonNode root = restClient.get()
                    .uri(arbeitnowUrl)
                    .header(HttpHeaders.ACCEPT, "application/json")
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null || !root.has("data") || !root.get("data").isArray()) {
                return jobs;
            }
            for (JsonNode item : root.get("data")) {
                String location = text(item, "location");
                if (!targetCountry.matchesText(location)) {
                    continue;
                }
                String description = formatHtmlToReadableText(text(item, "description"));
                String applyUrl = text(item, "url");
                if (!StringUtils.hasText(applyUrl) || applyUrl.length() > 512) {
                    continue;
                }
                String title = text(item, "title");
                String company = defaultIfBlank(text(item, "company_name"), "Unknown");
                String tags = extractStringArray(item.get("tags"));
                boolean apiVisaSponsorship = item.path("visa_sponsorship").asBoolean(false);

                if (StringUtils.hasText(description)) {
                    jobs.add(JobPosting.builder()
                            .title(truncate(title, 300))
                            .company(truncate(company, 200))
                            .location(truncate(defaultIfBlank(location, targetCountry.label()), 200))
                            .country(targetCountry.label())
                            .techStack(truncate(tags, 1000))
                            .sponsorshipAvailable(apiVisaSponsorship ? Boolean.TRUE : null)
                            .description(description)
                            .applyUrl(applyUrl)
                            .source("ARBEITNOW")
                            .build());
                }
            }
        } catch (Exception ex) {
            log.warn("Arbeitnow API fetch failed: {}", ex.getMessage());
        }
        return jobs;
    }

    private boolean matchesTechStack(JobPosting job, List<String> keywords) {
        if (keywords.isEmpty()) {
            return true;
        }
        String searchable = String.join(" ",
                        Objects.toString(job.getTitle(), ""),
                        Objects.toString(job.getTechStack(), ""),
                        Objects.toString(job.getDescription(), ""))
                .toLowerCase(Locale.ROOT);
        for (String keyword : keywords) {
            if (containsBoundaryToken(searchable, keyword)) {
                return true;
            }
            String baseToken = keyword.replaceAll("\\s+\\d+(\\.\\d+)*$", "").trim();
            if (baseToken.length() >= 3 && containsBoundaryToken(searchable, baseToken)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsBoundaryToken(String text, String token) {
        if (!StringUtils.hasText(text) || !StringUtils.hasText(token)) {
            return false;
        }
        String pattern = "(?<![a-z0-9+#])" + Pattern.quote(token.toLowerCase(Locale.ROOT)) + "(?![a-z0-9+#])";
        return Pattern.compile(pattern).matcher(text).find();
    }

    private boolean matchesTargetCountry(JobPosting job, TargetCountry targetCountry) {
        return targetCountry.matchesText(job.getLocation());
    }

    private void enforcePoliteRateLimit() {
        long now = System.currentTimeMillis();
        long previous = lastHtmlFetchEpochMs.getAndSet(now);
        long elapsed = now - previous;
        if (previous > 0 && elapsed < MIN_SCRAPE_INTERVAL_MS) {
            try {
                Thread.sleep(MIN_SCRAPE_INTERVAL_MS - elapsed);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private String formatHtmlToReadableText(String rawHtml) {
        if (!StringUtils.hasText(rawHtml)) {
            return "";
        }
        Document doc = Jsoup.parse(rawHtml);
        doc.select("script, style, noscript").remove();
        doc.select("br").append("\\n");
        doc.select("li").prepend("• ").append("\\n");
        doc.select("p, h1, h2, h3, h4, h5, h6, div").append("\\n");
        String text = doc.text().replace("\\n", "\n");
        return text.replaceAll("[ \\t]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    private String stripQueryParams(String url) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        int qIdx = url.indexOf('?');
        return qIdx > 0 ? url.substring(0, qIdx) : url;
    }

    private String extractSkillsArray(JsonNode skillsNode) {
        if (skillsNode == null || !skillsNode.isArray()) {
            return "";
        }
        List<String> values = new ArrayList<>();
        for (JsonNode element : skillsNode) {
            String skill = element.path("skill").asText("").trim();
            if (StringUtils.hasText(skill)) {
                values.add(skill);
            }
        }
        return String.join(", ", values);
    }

    private String extractStringArray(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return "";
        }
        List<String> values = new ArrayList<>();
        for (JsonNode element : arrayNode) {
            if (element.isTextual() && StringUtils.hasText(element.asText())) {
                values.add(element.asText().trim());
            }
        }
        return values.stream().collect(Collectors.joining(", "));
    }

    private String extractMyCareersFutureSalary(JsonNode salaryNode) {
        if (salaryNode == null || salaryNode.isMissingNode() || salaryNode.isNull()) {
            return null;
        }
        long min = salaryNode.path("minimum").asLong(0);
        long max = salaryNode.path("maximum").asLong(0);
        if (min <= 0 && max <= 0) {
            return null;
        }
        if (min > 0 && max > 0) {
            return String.format(Locale.US, "SGD %,d - %,d / mo", min, max);
        }
        return String.format(Locale.US, "SGD %,d / mo", Math.max(min, max));
    }

    private String text(JsonNode node, String field) {
        JsonNode child = node.get(field);
        return child != null && !child.isNull() ? child.asText("").trim() : "";
    }

    private String defaultIfBlank(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private String normalizeInlineWhitespace(String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").trim();
    }
}
