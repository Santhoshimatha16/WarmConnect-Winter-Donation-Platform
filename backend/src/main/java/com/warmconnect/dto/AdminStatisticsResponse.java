package com.warmconnect.dto;

import java.util.Map;

public record AdminStatisticsResponse(
        long totalDonations,
        Map<String, Long> donationsByStatus,
        long totalBeneficiaryRequests,
        Map<String, Long> beneficiaryRequestsByStatus,
        long totalVolunteers,
        long totalPickupSchedules,
        Map<String, Long> pickupSchedulesByStatus,
        long completedDistributions,
        Map<String, Long> donationsByItemType) {
}
