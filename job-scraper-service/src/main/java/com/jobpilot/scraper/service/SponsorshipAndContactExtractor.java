package com.jobpilot.scraper.service;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SponsorshipAndContactExtractor {

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}");

    private static final List<String> NEGATIVE_SPONSORSHIP_PHRASES = List.of(
            "no visa sponsorship",
            "no sponsorship",
            "not offer sponsorship",
            "not offer visa sponsorship",
            "not provide sponsorship",
            "not provide visa sponsorship",
            "not sponsoring",
            "not able to sponsor",
            "do not sponsor",
            "does not sponsor",
            "doesn't sponsor",
            "unable to sponsor",
            "cannot sponsor",
            "can't sponsor",
            "will not sponsor",
            "without sponsorship",
            "without visa sponsorship",
            "sponsorship is not available",
            "sponsorship not available",
            "no work permit sponsorship",
            "must have existing work rights",
            "must already have the right to work",
            "full working rights required",
            "unrestricted work rights",
            "only singaporeans",
            "singaporeans only",
            "singaporeans and prs only",
            "singapore citizens and prs only",
            "citizens and permanent residents only",
            "citizens or permanent residents only",
            "citizens / prs only",
            "pr or citizen only",
            "australian citizens only",
            "new zealand citizens only",
            "omani nationals only",
            "open to omani nationals",
            "omanis only",
            "omanisation",
            "omanization",
            "uae nationals only",
            "emiratisation",
            "emiratis only",
            "saudi nationals only",
            "saudization",
            "nationals only",
            "local candidates only"
    );

    private static final List<String> POSITIVE_SPONSORSHIP_PHRASES = List.of(
            "visa sponsorship",
            "sponsorship available",
            "sponsorship provided",
            "sponsorship offered",
            "sponsorship considered",
            "open to sponsorship",
            "will sponsor",
            "we sponsor",
            "can sponsor",
            "offer sponsorship",
            "provide sponsorship",
            "provides sponsorship",
            "offers sponsorship",
            "visa support",
            "visa transfer",
            "work visa",
            "sponsor work visa",
            "work permit sponsorship",
            "work authorization sponsorship",
            "employment pass",
            "work pass",
            "ep holder",
            "s pass",
            "relocation assistance",
            "relocation package",
            "relocation support",
            "relocation provided",
            "relocation benefit",
            "482 visa",
            "subclass 482",
            "accredited employer",
            "aewv",
            "golden visa"
    );

    private static final List<String> IGNORED_EMAIL_PREFIXES = List.of(
            "noreply", "no-reply", "donotreply", "do-not-reply", "mailer-daemon", "postmaster",
            "dataprotection", "sg.dataprotection", "privacy", "dpo", "pdpa", "gdpr",
            "legal", "compliance", "unsubscribe", "abuse", "accessibility", "feedback", "support"
    );

    private static final List<String> IGNORED_EMAIL_DOMAINS = List.of(
            "example.com", "example.org", "test.com", "sentry.io", "wixpress.com",
            "linkedin.com", "indeed.com", "naukri.com", "mycareersfuture.gov.sg",
            "remotive.com", "jobicy.com", "himalayas.app", "workingnomads.com"
    );

    private static final List<String> BOILERPLATE_EMAIL_CONTEXT = List.of(
            "accommodation", "special assistance", "disability", "equal employment",
            "data protection", "privacy", "pdpa", "gdpr", "withdraw consent",
            "ethical usage", "reasonable adjustment"
    );

    public EligibilityInfo analyze(String title, String description) {
        String combined = (StringUtils.hasText(title) ? title : "") + "\n"
                + (StringUtils.hasText(description) ? description : "");
        String lower = combined.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");

        boolean restricted = false;
        String sanitized = lower;
        for (String neg : NEGATIVE_SPONSORSHIP_PHRASES) {
            if (sanitized.contains(neg)) {
                restricted = true;
                sanitized = sanitized.replace(neg, " ");
            }
        }

        boolean sponsorship = false;
        if (!restricted) {
            for (String pos : POSITIVE_SPONSORSHIP_PHRASES) {
                if (sanitized.contains(pos)) {
                    sponsorship = true;
                    break;
                }
            }
        }

        String contactEmail = extractCompanyOrHrEmail(combined, lower);
        return new EligibilityInfo(sponsorship, restricted, contactEmail);
    }

    private String extractCompanyOrHrEmail(String rawText, String lowerText) {
        if (!StringUtils.hasText(rawText)) {
            return null;
        }
        Matcher matcher = EMAIL_PATTERN.matcher(rawText);
        Set<String> validEmails = new LinkedHashSet<>();
        while (matcher.find()) {
            String candidate = matcher.group().toLowerCase(Locale.ROOT);
            if (isIgnoredEmail(candidate) || isBoilerplateContextEmail(lowerText, matcher.start())) {
                continue;
            }
            validEmails.add(candidate);
        }
        if (validEmails.isEmpty()) {
            return null;
        }
        String joined = String.join(", ", validEmails);
        return joined.length() <= 255 ? joined : joined.substring(0, 255);
    }

    private boolean isBoilerplateContextEmail(String lowerText, int emailStartIdx) {
        int windowStart = Math.max(0, emailStartIdx - 180);
        int windowEnd = Math.min(lowerText.length(), emailStartIdx + 80);
        String snippet = lowerText.substring(windowStart, windowEnd);
        boolean mentionsBoilerplate = BOILERPLATE_EMAIL_CONTEXT.stream().anyMatch(snippet::contains);
        boolean mentionsApplyCv = snippet.contains("send your cv") || snippet.contains("send cv")
                || snippet.contains("send resume") || snippet.contains("send your resume")
                || snippet.contains("email your cv");
        return mentionsBoilerplate && !mentionsApplyCv;
    }

    private boolean isIgnoredEmail(String email) {
        int atIdx = email.indexOf('@');
        if (atIdx <= 0) {
            return true;
        }
        String local = email.substring(0, atIdx);
        String domain = email.substring(atIdx + 1);
        if (domain.endsWith(".png") || domain.endsWith(".jpg") || domain.endsWith(".svg") || domain.endsWith(".webp")) {
            return true;
        }
        for (String prefix : IGNORED_EMAIL_PREFIXES) {
            if (local.startsWith(prefix)) {
                return true;
            }
        }
        return IGNORED_EMAIL_DOMAINS.contains(domain);
    }

    public record EligibilityInfo(boolean sponsorshipAvailable, boolean explicitlyRestricted, String contactEmail) {
    }
}
