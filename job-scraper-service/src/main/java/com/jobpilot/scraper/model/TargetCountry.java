package com.jobpilot.scraper.model;

import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public enum TargetCountry {
    INDIA("India", "India", List.of(
            "india", "bengaluru", "bangalore", "hyderabad", "pune", "mumbai",
            "chennai", "delhi", "ncr", "gurgaon", "gurugram", "noida", "kolkata", "kochi", "ahmedabad"
    )),
    UAE("UAE", "United Arab Emirates", List.of(
            "uae", "united arab emirates", "dubai", "abu dhabi", "sharjah", "ajman", "ras al khaimah", "fujairah", "al ain"
    )),
    GULF("Gulf", "Dubai, United Arab Emirates", List.of(
            "gulf", "gcc", "uae", "united arab emirates", "dubai", "abu dhabi", "sharjah",
            "oman", "muscat", "qatar", "doha", "saudi", "saudi arabia", "riyadh", "jeddah", "kuwait", "bahrain", "manama"
    )),
    OMAN("Oman", "Oman", List.of(
            "oman", "muscat", "sohar", "salalah", "duqm"
    )),
    MUSCAT("Muscat", "Muscat, Oman", List.of(
            "muscat", "oman"
    )),
    SINGAPORE("Singapore", "Singapore", List.of(
            "singapore"
    )),
    AUSTRALIA("Australia", "Australia", List.of(
            "australia", "sydney", "melbourne", "brisbane", "perth", "adelaide", "canberra"
    )),
    NEW_ZEALAND("New Zealand", "New Zealand", List.of(
            "new zealand", "auckland", "wellington", "christchurch", "hamilton"
    ));

    private final String label;
    private final String linkedInLocation;
    private final List<String> matchTokens;
    private final List<Pattern> tokenPatterns;

    TargetCountry(String label, String linkedInLocation, List<String> matchTokens) {
        this.label = label;
        this.linkedInLocation = linkedInLocation;
        this.matchTokens = matchTokens;
        this.tokenPatterns = matchTokens.stream()
                .map(token -> Pattern.compile("(?<![a-z0-9])" + Pattern.quote(token) + "(?![a-z0-9])"))
                .toList();
    }

    public String label() {
        return label;
    }

    public String linkedInLocation() {
        return linkedInLocation;
    }

    public List<String> matchTokens() {
        return matchTokens;
    }

    public boolean matchesText(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return tokenPatterns.stream().anyMatch(pattern -> pattern.matcher(lower).find());
    }

    public static TargetCountry fromInput(String rawCountry) {
        if (!StringUtils.hasText(rawCountry)) {
            return INDIA;
        }
        String normalized = rawCountry.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "india", "in" -> INDIA;
            case "uae", "united arab emirates", "dubai", "abu dhabi" -> UAE;
            case "gulf", "gcc", "middle east" -> GULF;
            case "oman", "om" -> OMAN;
            case "muscat", "muscat, oman" -> MUSCAT;
            case "singapore", "sg" -> SINGAPORE;
            case "australia", "au" -> AUSTRALIA;
            case "new zealand", "nz", "newsland", "newzealand" -> NEW_ZEALAND;
            default -> throw new IllegalArgumentException(
                    "Unsupported country '" + rawCountry + "'. Allowed regions: India, UAE, Gulf, Oman, Muscat, Singapore, Australia, New Zealand.");
        };
    }

    public List<PortalLink> buildPortalLinks(List<String> techStack) {
        String query = (techStack == null || techStack.isEmpty())
                ? "Java Spring Boot"
                : String.join(" ", techStack);
        String encQuery = encode(query);
        String slugQuery = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        String encLoc = encode(linkedInLocation);

        return switch (this) {
            case INDIA -> List.of(
                    new PortalLink("Naukri.com", "NAUKRI",
                            "https://www.naukri.com/" + slugQuery + "-jobs?k=" + encQuery,
                            "India's largest job board"),
                    new PortalLink("LinkedIn India", "LINKEDIN",
                            "https://www.linkedin.com/jobs/search/?keywords=" + encQuery + "&location=" + encLoc,
                            "Professional network & direct recruiter postings"),
                    new PortalLink("Indeed India", "INDEED_INDIA",
                            "https://in.indeed.com/jobs?q=" + encQuery + "&l=India",
                            "Aggregated India engineering roles"),
                    new PortalLink("Instahyre", "INSTAHYRE",
                            "https://www.instahyre.com/search-jobs/?skills=" + encQuery,
                            "Curated tech & product hiring in India"),
                    new PortalLink("foundit", "FOUNDIT",
                            "https://www.foundit.in/srp/results?query=" + encQuery + "&locations=India",
                            "Formerly Monster India"),
                    new PortalLink("Apna", "APNA",
                            "https://apna.co/jobs?search=" + encQuery,
                            "Fast-growing India job marketplace")
            );
            case UAE, GULF -> List.of(
                    new PortalLink("Naukrigulf", "NAUKRIGULF",
                            "https://www.naukrigulf.com/" + slugQuery + "-jobs-in-uae",
                            "Leading Gulf & UAE job portal"),
                    new PortalLink("Bayt", "BAYT",
                            "https://www.bayt.com/en/uae/jobs/" + slugQuery + "-jobs/",
                            "Major Middle East & Gulf hiring platform"),
                    new PortalLink("GulfTalent", "GULFTALENT",
                            "https://www.gulftalent.com/uae/jobs/search?search_keyword=" + encQuery,
                            "Senior & tech roles across UAE & GCC"),
                    new PortalLink("LinkedIn UAE", "LINKEDIN",
                            "https://www.linkedin.com/jobs/search/?keywords=" + encQuery + "&location=" + encLoc,
                            "UAE & Gulf corporate openings"),
                    new PortalLink("Indeed UAE", "INDEED_UAE",
                            "https://ae.indeed.com/jobs?q=" + encQuery + "&l=United+Arab+Emirates",
                            "Aggregated UAE & Dubai roles")
            );
            case OMAN, MUSCAT -> List.of(
                    new PortalLink("Naukrigulf Oman", "NAUKRIGULF",
                            "https://www.naukrigulf.com/" + slugQuery + "-jobs-in-oman",
                            "Oman & Muscat engineering roles"),
                    new PortalLink("Bayt Oman", "BAYT",
                            "https://www.bayt.com/en/oman/jobs/" + slugQuery + "-jobs/",
                            "Oman & Muscat hiring board"),
                    new PortalLink("GulfTalent Oman", "GULFTALENT",
                            "https://www.gulftalent.com/oman/jobs/search?search_keyword=" + encQuery,
                            "GCC & Muscat opportunities"),
                    new PortalLink("LinkedIn Oman", "LINKEDIN",
                            "https://www.linkedin.com/jobs/search/?keywords=" + encQuery + "&location=" + encLoc,
                            "Muscat & Oman LinkedIn jobs"),
                    new PortalLink("Indeed Oman", "INDEED_OMAN",
                            "https://om.indeed.com/jobs?q=" + encQuery + "&l=" + encLoc,
                            "Aggregated Oman listings")
            );
            case SINGAPORE -> List.of(
                    new PortalLink("MyCareersFuture", "MYCAREERSFUTURE",
                            "https://www.mycareersfuture.gov.sg/search?search=" + encQuery,
                            "Official Singapore government job portal (live API enabled)"),
                    new PortalLink("LinkedIn Singapore", "LINKEDIN",
                            "https://www.linkedin.com/jobs/search/?keywords=" + encQuery + "&location=Singapore",
                            "Singapore tech & banking roles"),
                    new PortalLink("Indeed Singapore", "INDEED_SG",
                            "https://sg.indeed.com/jobs?q=" + encQuery + "&l=Singapore",
                            "Aggregated Singapore roles"),
                    new PortalLink("JobStreet SG", "JOBSTREET",
                            "https://sg.jobstreet.com/jobs?keywords=" + encQuery,
                            "Major Southeast Asia portal")
            );
            case AUSTRALIA -> List.of(
                    new PortalLink("SEEK Australia", "SEEK",
                            "https://www.seek.com.au/" + slugQuery + "-jobs",
                            "Australia's #1 job marketplace"),
                    new PortalLink("LinkedIn Australia", "LINKEDIN",
                            "https://www.linkedin.com/jobs/search/?keywords=" + encQuery + "&location=Australia",
                            "Sydney, Melbourne & remote AU roles"),
                    new PortalLink("Indeed Australia", "INDEED_AU",
                            "https://au.indeed.com/jobs?q=" + encQuery + "&l=Australia",
                            "Aggregated Australia listings")
            );
            case NEW_ZEALAND -> List.of(
                    new PortalLink("SEEK New Zealand", "SEEK",
                            "https://www.seek.co.nz/" + slugQuery + "-jobs",
                            "New Zealand's top job board"),
                    new PortalLink("Trade Me Jobs", "TRADEME",
                            "https://www.trademe.co.nz/a/jobs/search?search_string=" + encQuery,
                            "Popular NZ local & tech hiring board"),
                    new PortalLink("LinkedIn New Zealand", "LINKEDIN",
                            "https://www.linkedin.com/jobs/search/?keywords=" + encQuery + "&location=New%20Zealand",
                            "Auckland, Wellington & Christchurch jobs")
            );
        };
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public record PortalLink(String name, String source, String url, String note) {
    }
}
