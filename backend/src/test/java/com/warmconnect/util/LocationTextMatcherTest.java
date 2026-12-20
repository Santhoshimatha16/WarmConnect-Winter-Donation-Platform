package com.warmconnect.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocationTextMatcherTest {

    @Test
    void matchesNormalizedAreaPhraseWithinPickupAddress() {
        assertTrue(LocationTextMatcher.matches(
                "  Café-North  ", "12 Main Street, CAFE north"));
        assertTrue(LocationTextMatcher.servesArea(
                List.of("North Shore", "West End"),
                "42 Main Rd., NORTH-SHORE"));
    }

    @Test
    void requiresWholePhraseAndMeaningfulLocationText() {
        assertFalse(LocationTextMatcher.matches("York", "Yorktown"));
        assertFalse(LocationTextMatcher.matches("!!!", "York"));
        assertFalse(LocationTextMatcher.matches("York", "!!!"));
    }
}
