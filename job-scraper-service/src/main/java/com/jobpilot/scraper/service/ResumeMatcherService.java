package com.jobpilot.scraper.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class ResumeMatcherService {

    private static final Pattern YEARS_PATTERN = Pattern.compile("(\\d{1,2})\\s*\\+?\\s*(?:-|to)?\\s*(\\d{1,2})?\\s*years?");
    private static final Pattern EXPERIENCE_YEARS_PATTERN = Pattern.compile(
            "(?:minimum|at least|with|have|having|around|over)?\\s*(\\d{1,2})\\s*\\+?\\s*(?:-|to)?\\s*(\\d{1,2})?\\s*years?\\s+(?:of\\s+)?(?:relevant\\s+|hands-on\\s+|practical\\s+|software\\s+|enterprise\\s+|backend\\s+|java\\s+|development\\s+)?experience");

    private static final Map<String, List<String>> SKILL_ALIASES = new LinkedHashMap<>();
    private static final List<String> MISMATCHED_PRIMARY_TITLE_STACKS = List.of(
            "python", "django", "flask", ".net", "c#", "asp.net", "php", "laravel",
            "ruby", "rails", "golang", "ios", "swift", "flutter",
            "sap", "s/4hana", "abap", "successfactors", "ariba", "salesforce", "servicenow", "workday", "cobol",
            "project manager", "project management", "program manager", "scrum master",
            "business analyst", "functional consultant", "functional lead",
            "sales", "recruiter", "talent acquisition", "account manager", "marketing", "finance manager"
    );
    private static final List<String> ARCHITECTURE_CRITERIA = List.of(
            "microservices", "rest api", "restful", "event-driven", "distributed",
            "ci/cd", "cloud", "agile", "scrum", "production support", "code review", "mentoring", "system integration"
    );

    static {
        SKILL_ALIASES.put("Java", List.of("java", "java 8", "java 11", "java 17", "java 21"));
        SKILL_ALIASES.put("Spring Boot", List.of("spring boot", "springboot", "spring boot 3"));
        SKILL_ALIASES.put("Spring MVC", List.of("spring mvc", "spring framework"));
        SKILL_ALIASES.put("Spring Cloud", List.of("spring cloud", "spring gateway", "spring security"));
        SKILL_ALIASES.put("Microservices", List.of("microservices", "microservice"));
        SKILL_ALIASES.put("REST APIs", List.of("rest api", "rest apis", "restful", "rest"));
        SKILL_ALIASES.put("Apache Kafka", List.of("apache kafka", "kafka"));
        SKILL_ALIASES.put("SQL", List.of("sql"));
        SKILL_ALIASES.put("MySQL", List.of("mysql"));
        SKILL_ALIASES.put("Oracle", List.of("oracle database", "oracle db", "pl/sql", "oracle sql"));
        SKILL_ALIASES.put("PostgreSQL", List.of("postgresql", "postgres"));
        SKILL_ALIASES.put("Cassandra", List.of("cassandra", "apache cassandra"));
        SKILL_ALIASES.put("Redis", List.of("redis"));
        SKILL_ALIASES.put("MongoDB", List.of("mongodb", "mongo"));
        SKILL_ALIASES.put("Hibernate / JPA", List.of("hibernate", "jpa", "spring data jpa"));
        SKILL_ALIASES.put("OpenShift", List.of("openshift", "red hat openshift"));
        SKILL_ALIASES.put("Docker", List.of("docker", "containers", "containerization"));
        SKILL_ALIASES.put("Kubernetes", List.of("kubernetes", "k8s"));
        SKILL_ALIASES.put("Google Cloud (GCP)", List.of("google cloud", "gcp"));
        SKILL_ALIASES.put("AWS", List.of("aws", "amazon web services"));
        SKILL_ALIASES.put("Azure", List.of("azure", "microsoft azure"));
        SKILL_ALIASES.put("Jenkins", List.of("jenkins"));
        SKILL_ALIASES.put("Maven", List.of("maven"));
        SKILL_ALIASES.put("Gradle", List.of("gradle"));
        SKILL_ALIASES.put("Git", List.of("git", "github", "bitbucket", "gitlab"));
        SKILL_ALIASES.put("CI/CD", List.of("ci/cd", "cicd", "continuous integration"));
        SKILL_ALIASES.put("Splunk", List.of("splunk"));
        SKILL_ALIASES.put("React JS", List.of("react", "reactjs", "react js"));
        SKILL_ALIASES.put("JavaScript", List.of("javascript", "ecmascript"));
        SKILL_ALIASES.put("TypeScript", List.of("typescript"));
        SKILL_ALIASES.put("HTML5 / CSS3", List.of("html5", "html", "css3", "css"));
        SKILL_ALIASES.put("EJB / Struts", List.of("ejb", "struts", "struts 2"));
        SKILL_ALIASES.put("Generative AI / LLM", List.of("generative ai", "genai", "llm", "spring ai", "claude", "openai"));
        SKILL_ALIASES.put("JUnit / Mockito", List.of("junit", "mockito", "unit testing"));
        SKILL_ALIASES.put("Python", List.of("python", "django", "flask", "fastapi"));
        SKILL_ALIASES.put(".NET / C#", List.of(".net", "c#", "asp.net", "dotnet"));
        SKILL_ALIASES.put("Golang", List.of("golang", "go developer"));
        SKILL_ALIASES.put("Node.js", List.of("node.js", "nodejs", "express"));
        SKILL_ALIASES.put("Angular", List.of("angular"));
        SKILL_ALIASES.put("PHP / Laravel", List.of("php", "laravel"));
        SKILL_ALIASES.put("Ruby / Rails", List.of("ruby", "ruby on rails"));
        SKILL_ALIASES.put("SAP / S/4HANA", List.of("sap", "s/4hana", "successfactors", "ariba", "sap activate", "abap"));
        SKILL_ALIASES.put("PMP / PRINCE2", List.of("pmp", "prince2", "pmi"));
        SKILL_ALIASES.put("Salesforce", List.of("salesforce", "apex"));
        SKILL_ALIASES.put("ServiceNow", List.of("servicenow"));
        SKILL_ALIASES.put("Workday", List.of("workday"));
        SKILL_ALIASES.put("Terraform / Ansible", List.of("terraform", "ansible"));
        SKILL_ALIASES.put("Kotlin / Scala", List.of("kotlin", "scala"));
        SKILL_ALIASES.put("C / C++", List.of("c++", "embedded c"));
        SKILL_ALIASES.put("GraphQL", List.of("graphql"));
        SKILL_ALIASES.put("QA / Selenium", List.of("selenium", "cypress", "playwright"));
    }

    private final ResumeFileLoader resumeFileLoader;

    @Autowired
    public ResumeMatcherService(ResumeFileLoader resumeFileLoader) {
        this.resumeFileLoader = resumeFileLoader;
    }

    public String fetchDefaultResumePlainText() {
        return resumeFileLoader.loadResumePlainText();
    }

    public Map<String, Object> getResumeStatus() {
        ResumeFileLoader.ResumeStatus fileStatus = resumeFileLoader.inspectStatus();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("loaded", fileStatus.loaded());
        status.put("fileName", fileStatus.fileName());
        status.put("directory", fileStatus.directory());
        status.put("lastModified", fileStatus.lastModified());
        status.put("charLength", fileStatus.charLength());
        status.put("error", fileStatus.error());
        if (fileStatus.loaded()) {
            List<String> skills = extractSkills(normalize(resumeFileLoader.loadResumePlainText()));
            status.put("detectedSkills", skills);
            status.put("skillCount", skills.size());
        } else {
            status.put("detectedSkills", List.of());
            status.put("skillCount", 0);
        }
        return status;
    }

    public MatchEvaluation evaluateMatch(
            String resumePlainText,
            String jobTitle,
            String jobTechStack,
            String jobDescription,
            List<String> searchedTechStack) {
        String resumeLower = normalize(resumePlainText);
        String titleLower = normalize(jobTitle);
        String jdCombinedLower = normalize(jobTitle + " " + jobTechStack + " " + jobDescription);

        List<String> resumeSkills = extractSkills(resumeLower);
        List<String> jobSkills = extractSkills(jdCombinedLower);

        List<String> matchedSkills = new ArrayList<>();
        List<String> missingSkills = new ArrayList<>();
        for (String jobSkill : jobSkills) {
            if (resumeSkills.contains(jobSkill)) {
                matchedSkills.add(jobSkill);
            } else {
                missingSkills.add(jobSkill);
            }
        }

        // 1. Technical skill overlap against job criteria (55 pts)
        double skillPoints;
        if (jobSkills.isEmpty()) {
            skillPoints = 0.0;
        } else {
            skillPoints = (matchedSkills.size() / (double) jobSkills.size()) * 55.0;
        }

        // 2. Requested search stack criteria presence in both job & resume (20 pts)
        double searchStackPoints = scoreSearchStack(searchedTechStack, jdCombinedLower, resumeLower);

        // 3. Experience & seniority alignment (15 pts)
        double experiencePoints = scoreExperienceAlignment(resumeLower, titleLower, jdCombinedLower);

        // 4. Architecture & engineering criteria overlap (10 pts)
        double architecturePoints = scoreArchitectureCriteria(resumeLower, jdCombinedLower);

        double total = skillPoints + searchStackPoints + experiencePoints + architecturePoints;

        // Penalize when the job title primarily targets a stack/domain absent from the resume
        boolean domainMismatch = false;
        for (String stack : MISMATCHED_PRIMARY_TITLE_STACKS) {
            if (containsToken(titleLower, stack) && !containsToken(resumeLower, stack)) {
                domainMismatch = true;
                total -= 45.0;
                break;
            }
        }

        // Non-technical or insufficient-technical-match safety caps so generic roles never pass >= 80%
        if (matchedSkills.isEmpty()) {
            total = Math.min(total, 25.0);
        } else if (matchedSkills.size() == 1 || domainMismatch) {
            total = Math.min(total, 45.0);
        }

        // If caller searched explicit tech keywords and zero searched keywords appear in the JD, cap well below pass threshold
        if (searchedTechStack != null && !searchedTechStack.isEmpty() && searchStackPoints == 0.0) {
            total = Math.min(total, 40.0);
        }

        int finalScore = (int) Math.round(Math.max(0.0, Math.min(100.0, total)));
        return new MatchEvaluation(finalScore, matchedSkills, missingSkills);
    }

    private double scoreSearchStack(List<String> searchedTechStack, String jdLower, String resumeLower) {
        if (searchedTechStack == null || searchedTechStack.isEmpty()) {
            return 20.0;
        }
        int matched = 0;
        int count = 0;
        for (String kw : searchedTechStack) {
            if (!StringUtils.hasText(kw)) continue;
            count++;
            String token = kw.trim().toLowerCase(Locale.ROOT);
            String base = token.replaceAll("\\s+\\d+(\\.\\d+)*$", "").trim();
            boolean inJob = containsToken(jdLower, token) || (base.length() >= 3 && containsToken(jdLower, base));
            boolean inResume = containsToken(resumeLower, token) || (base.length() >= 3 && containsToken(resumeLower, base));
            if (inJob && inResume) {
                matched++;
            } else if (inJob) {
                matched += 0; // Job asks for something not on candidate resume
            }
        }
        if (count == 0) return 20.0;
        return (matched / (double) count) * 20.0;
    }

    private double scoreExperienceAlignment(String resumeLower, String titleLower, String jdLower) {
        if (titleLower.contains("intern") || titleLower.contains("fresher") || titleLower.contains("trainee")) {
            return 4.0;
        }
        int candidateYears = extractMaxYears(resumeLower);
        int jdMinYears = extractMinRequiredYears(jdLower);

        if (jdMinYears == 0) {
            // Check seniority keywords
            boolean seniorResume = resumeLower.contains("senior") || resumeLower.contains("lead") || candidateYears >= 7;
            boolean seniorJob = titleLower.contains("senior") || titleLower.contains("lead")
                    || titleLower.contains("principal") || titleLower.contains("architect")
                    || titleLower.contains("staff") || titleLower.contains("backend")
                    || titleLower.contains("java");
            return (seniorResume && seniorJob) ? 15.0 : 11.0;
        }
        if (candidateYears == 0) {
            return 10.0;
        }
        if (candidateYears >= jdMinYears) {
            return 15.0;
        }
        int gap = jdMinYears - candidateYears;
        return gap == 1 ? 11.0 : 5.0;
    }

    private double scoreArchitectureCriteria(String resumeLower, String jdLower) {
        int jdCriteria = 0;
        int matched = 0;
        for (String criterion : ARCHITECTURE_CRITERIA) {
            if (containsToken(jdLower, criterion)) {
                jdCriteria++;
                if (containsToken(resumeLower, criterion)) {
                    matched++;
                }
            }
        }
        if (jdCriteria == 0) {
            return 0.0;
        }
        return Math.min(10.0, (matched / (double) jdCriteria) * 10.0);
    }

    private int extractMaxYears(String text) {
        Matcher m = YEARS_PATTERN.matcher(text);
        int max = 0;
        while (m.find()) {
            try {
                int first = Integer.parseInt(m.group(1));
                if (first <= 35) max = Math.max(max, first);
                if (m.group(2) != null) {
                    int second = Integer.parseInt(m.group(2));
                    if (second <= 35) max = Math.max(max, second);
                }
            } catch (NumberFormatException ignored) {
                // ignore
            }
        }
        return max;
    }

    private int extractMinRequiredYears(String text) {
        Matcher m = EXPERIENCE_YEARS_PATTERN.matcher(text);
        int minRequired = 0;
        while (m.find()) {
            try {
                int first = Integer.parseInt(m.group(1));
                if (first > 0 && first <= 15) {
                    minRequired = Math.max(minRequired, first);
                }
            } catch (NumberFormatException ignored) {
                // ignore
            }
        }
        return minRequired;
    }

    public List<String> extractSkills(String textLower) {
        List<String> found = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : SKILL_ALIASES.entrySet()) {
            for (String alias : entry.getValue()) {
                if (containsToken(textLower, alias)) {
                    found.add(entry.getKey());
                    break;
                }
            }
        }
        return found;
    }

    private boolean containsToken(String text, String token) {
        if (!StringUtils.hasText(text) || !StringUtils.hasText(token)) {
            return false;
        }
        String pattern = "(?<![a-z0-9+#])" + Pattern.quote(token.toLowerCase(Locale.ROOT)) + "(?![a-z0-9+#])";
        return Pattern.compile(pattern).matcher(text).find();
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    public record MatchEvaluation(int score, List<String> matchedSkills, List<String> missingSkills) {
    }
}
