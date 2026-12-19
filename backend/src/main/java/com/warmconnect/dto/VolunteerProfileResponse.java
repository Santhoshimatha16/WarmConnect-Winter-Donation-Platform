package com.warmconnect.dto;

import com.warmconnect.model.VolunteerProfile;

import java.util.List;

public record VolunteerProfileResponse(
        String volunteerId,
        boolean available,
        List<String> serviceAreas,
        int maxActiveAssignments,
        int activeAssignments) {

    public static VolunteerProfileResponse from(VolunteerProfile profile) {
        return new VolunteerProfileResponse(
                profile.getVolunteerId(),
                profile.isAvailable(),
                List.copyOf(profile.getServiceAreas()),
                profile.getMaxActiveAssignments(),
                profile.getActiveAssignments());
    }
}
