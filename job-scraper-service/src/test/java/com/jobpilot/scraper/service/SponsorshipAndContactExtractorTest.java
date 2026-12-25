package com.jobpilot.scraper.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SponsorshipAndContactExtractorTest {

    private final SponsorshipAndContactExtractor extractor = new SponsorshipAndContactExtractor();

    @Test
    void detectsPositiveVisaSponsorship() {
        var info = extractor.analyze(
                "Senior Java Engineer",
                "We offer visa sponsorship and relocation assistance for strong Java Spring Boot candidates."
        );
        assertTrue(info.sponsorshipAvailable());
    }

    @Test
    void rejectsNegativeSponsorshipPhrases() {
        var info = extractor.analyze(
                "Senior Java Engineer",
                "Sorry, we do not offer visa sponsorship. Local candidates only."
        );
        assertFalse(info.sponsorshipAvailable());
        assertNull(info.contactEmail());
    }

    @Test
    void extractsHrEmailEvenWhenNoSponsorshipProvided() {
        var info = extractor.analyze(
                "Backend Java Lead",
                "No sponsorship available for this role. Send your CV directly to hr.talent@dubai-tech.ae."
        );
        assertFalse(info.sponsorshipAvailable());
        assertEquals("hr.talent@dubai-tech.ae", info.contactEmail());
    }

    @Test
    void ignoresDataProtectionAndPrivacyBoilerplateEmails() {
        var info = extractor.analyze(
                "Java Developer",
                "Apply online. To withdraw PDPA consent contact sg.dataprotection@persolapac.com or privacy@acme.com."
        );
        assertFalse(info.sponsorshipAvailable());
        assertNull(info.contactEmail());
    }

    @Test
    void marksOmaniNationalsOnlyRestrictedAndIgnoresAccommodationEmail() {
        var info = extractor.analyze(
                "Customer Facing Project Management Expert",
                "This role is open to Omani nationals only. "
                        + "If you are in need of accommodation or special assistance to navigate our website, "
                        + "send an email to Careers@sap.com."
        );
        assertFalse(info.sponsorshipAvailable());
        assertTrue(info.explicitlyRestricted());
        assertNull(info.contactEmail());
    }
}
