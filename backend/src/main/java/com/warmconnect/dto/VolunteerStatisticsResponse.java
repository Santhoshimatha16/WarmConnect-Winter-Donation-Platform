package com.warmconnect.dto;

import java.util.Map;

public record VolunteerStatisticsResponse(
        long totalDonationsHandled,
        long activeAssignments,
        long assignedDonations,
        long pickedUpDonations,
        long completedPickups,
        long upcomingPickupSchedules,
        Map<String, Long> donationsByStatus) {
}
