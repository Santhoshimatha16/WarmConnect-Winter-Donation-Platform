package com.warmconnect.dto;

import java.util.Map;

public record BeneficiaryStatisticsResponse(
        long totalRequests,
        Map<String, Long> requestsByStatus) {
}
