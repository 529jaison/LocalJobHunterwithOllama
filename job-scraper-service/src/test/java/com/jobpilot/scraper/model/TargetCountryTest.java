package com.jobpilot.scraper.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetCountryTest {

    @Test
    void matchesOnlyTargetCountryUsingWordBoundaries() {
        assertTrue(TargetCountry.OMAN.matchesText("Muscat, Oman"));
        assertFalse(TargetCountry.OMAN.matchesText("Remote - Domain architecture across EMEA"));
        assertFalse(TargetCountry.OMAN.matchesText("Dubai, United Arab Emirates"));

        assertTrue(TargetCountry.UAE.matchesText("Dubai, United Arab Emirates"));
        assertFalse(TargetCountry.UAE.matchesText("Muscat, Oman"));

        assertTrue(TargetCountry.INDIA.matchesText("Bengaluru, Karnataka, India"));
        assertFalse(TargetCountry.INDIA.matchesText("Indianapolis, Indiana, United States"));

        assertTrue(TargetCountry.SINGAPORE.matchesText("Singapore"));
        assertFalse(TargetCountry.SINGAPORE.matchesText("Sydney, Australia"));
    }
}
