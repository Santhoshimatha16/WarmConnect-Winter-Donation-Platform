package com.warmconnect.util;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

public final class LocationTextMatcher {

    private LocationTextMatcher() {
    }

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKD)
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}+", "")
                .replaceAll("['’]", "")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
        return normalized.replaceAll("\\s+", " ");
    }

    public static boolean matches(String serviceArea, String pickupLocation) {
        String area = normalize(serviceArea);
        String location = normalize(pickupLocation);
        return !area.isEmpty()
                && !location.isEmpty()
                && (" " + location + " ").contains(" " + area + " ");
    }

    public static boolean servesArea(List<String> serviceAreas, String pickupLocation) {
        return serviceAreas != null
                && serviceAreas.stream().anyMatch(area -> matches(area, pickupLocation));
    }
}
