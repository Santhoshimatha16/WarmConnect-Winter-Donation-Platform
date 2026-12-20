package com.warmconnect.dto;

import java.util.Map;

public record DonorStatisticsResponse(
        long totalDonations,
        Map<String, Long> donationsByStatus) {
}
