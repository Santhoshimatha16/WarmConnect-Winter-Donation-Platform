package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.VolunteerProfile;

import java.util.List;
import java.util.Optional;

public interface VolunteerRepository {

    VolunteerProfile createProfile(VolunteerProfile profile);

    Optional<VolunteerProfile> findProfile(String volunteerId);

    Optional<VolunteerProfile> updateProfile(
            String volunteerId,
            boolean available,
            List<String> serviceAreas,
            int maxActiveAssignments);

    List<VolunteerProfile> findAllProfiles();

    List<VolunteerProfile> findEligibleProfiles(String pickupLocation);

    Optional<Donation> assignDonation(
            String donationId,
            String volunteerId,
            String pickupLocation);

    Optional<Donation> transitionDonation(
            String donationId,
            String volunteerId,
            DonationStatus expectedStatus,
            DonationStatus targetStatus,
            boolean clearVolunteerId);

    int countActiveAssignments(String volunteerId);

    List<Donation> findAssignedDonations(String volunteerId);
}
