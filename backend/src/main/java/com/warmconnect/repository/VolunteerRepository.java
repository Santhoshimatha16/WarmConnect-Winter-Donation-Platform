package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.model.VolunteerProfile;

import java.time.Instant;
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

    default Optional<Donation> transitionDonation(
            String donationId,
            String volunteerId,
            DonationStatus expectedStatus,
            DonationStatus targetStatus,
            boolean clearVolunteerId,
            Instant expectedPickupScheduledAt,
            PickupScheduleStatus expectedPickupScheduleStatus) {
        return transitionDonation(
                donationId,
                volunteerId,
                expectedStatus,
                targetStatus,
                clearVolunteerId);
    }

    Optional<Donation> schedulePickup(
            String donationId,
            String volunteerId,
            Instant scheduledAt,
            String pickupLocation);

    Optional<Donation> transitionPickupSchedule(
            String donationId,
            String volunteerId,
            Instant scheduledAt,
            PickupScheduleStatus expectedStatus,
            PickupScheduleStatus targetStatus);

    int countActiveAssignments(String volunteerId);

    List<Donation> findAssignedDonations(String volunteerId);

    List<Donation> findDonationsByVolunteerId(String volunteerId);
}
