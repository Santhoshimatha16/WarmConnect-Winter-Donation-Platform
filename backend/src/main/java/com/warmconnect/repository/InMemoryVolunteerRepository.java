package com.warmconnect.repository;

import com.warmconnect.exception.VolunteerConflictException;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.VolunteerProfile;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
@Profile("local")
public class InMemoryVolunteerRepository implements VolunteerRepository {

    private final DonationRepository donationRepository;
    private final ConcurrentHashMap<String, VolunteerProfile> profiles =
            new ConcurrentHashMap<>();

    public InMemoryVolunteerRepository(DonationRepository donationRepository) {
        this.donationRepository = donationRepository;
    }

    @Override
    public synchronized VolunteerProfile createProfile(VolunteerProfile profile) {
        VolunteerProfile existing = profiles.putIfAbsent(
                profile.getVolunteerId(), copy(profile));
        if (existing != null) {
            throw new VolunteerConflictException("Volunteer profile already exists");
        }
        return copy(profile);
    }

    @Override
    public synchronized Optional<VolunteerProfile> findProfile(String volunteerId) {
        return Optional.ofNullable(profiles.get(volunteerId)).map(this::copy);
    }

    @Override
    public synchronized Optional<VolunteerProfile> updateProfile(
            String volunteerId,
            boolean available,
            List<String> serviceAreas,
            int maxActiveAssignments) {
        VolunteerProfile current = profiles.get(volunteerId);
        if (current == null) {
            return Optional.empty();
        }
        if (current.getActiveAssignments() > maxActiveAssignments) {
            throw new VolunteerConflictException(
                    "Maximum capacity cannot be less than active assignments");
        }
        current.setAvailable(available);
        current.setServiceAreas(serviceAreas);
        current.setMaxActiveAssignments(maxActiveAssignments);
        return Optional.of(copy(current));
    }

    @Override
    public synchronized List<VolunteerProfile> findAllProfiles() {
        return profiles.values().stream().map(this::copy).toList();
    }

    @Override
    public synchronized List<VolunteerProfile> findEligibleProfiles(String pickupLocation) {
        String area = normalizeArea(pickupLocation);
        return profiles.values().stream()
                .filter(VolunteerProfile::isAvailable)
                .filter(profile -> profile.getActiveAssignments()
                        < profile.getMaxActiveAssignments())
                .filter(profile -> profile.getServiceAreas().stream()
                        .anyMatch(serviceArea -> normalizeArea(serviceArea).equals(area)))
                .map(this::copy)
                .toList();
    }

    @Override
    public synchronized Optional<Donation> assignDonation(
            String donationId,
            String volunteerId,
            String pickupLocation) {
        VolunteerProfile profile = profiles.get(volunteerId);
        if (profile == null
                || !profile.isAvailable()
                || profile.getActiveAssignments() >= profile.getMaxActiveAssignments()
                || profile.getServiceAreas().stream()
                        .noneMatch(area -> normalizeArea(area).equals(normalizeArea(pickupLocation)))) {
            return Optional.empty();
        }

        Optional<Donation> donation = donationRepository.updateStatus(
                donationId,
                DonationStatus.AVAILABLE,
                DonationStatus.ASSIGNED,
                volunteerId,
                false);
        donation.ifPresent(ignored ->
                profile.setActiveAssignments(profile.getActiveAssignments() + 1));
        return donation;
    }

    @Override
    public synchronized Optional<Donation> transitionDonation(
            String donationId,
            String volunteerId,
            DonationStatus expectedStatus,
            DonationStatus targetStatus,
            boolean clearVolunteerId) {
        if (!expectedStatus.canTransitionTo(targetStatus)
                || (clearVolunteerId
                && !(expectedStatus == DonationStatus.ASSIGNED
                && targetStatus == DonationStatus.AVAILABLE))) {
            return Optional.empty();
        }

        boolean releasesCapacity = releasesCapacity(expectedStatus, targetStatus);
        VolunteerProfile profile = releasesCapacity ? profiles.get(volunteerId) : null;
        if (releasesCapacity
                && (profile == null || profile.getActiveAssignments() < 1)) {
            return Optional.empty();
        }

        Optional<Donation> updated = donationRepository.updateStatus(
                donationId,
                expectedStatus,
                targetStatus,
                null,
                clearVolunteerId);
        if (updated.isPresent() && releasesCapacity) {
            profile.setActiveAssignments(profile.getActiveAssignments() - 1);
        }
        return updated;
    }

    @Override
    public synchronized List<Donation> findAssignedDonations(String volunteerId) {
        return donationRepository.findAll().stream()
                .filter(donation -> volunteerId.equals(donation.getVolunteerId()))
                .filter(donation -> DonationStatus.ASSIGNED.name().equals(donation.getStatus())
                        || DonationStatus.PICKED_UP.name().equals(donation.getStatus()))
                .toList();
    }

    @Override
    public synchronized int countActiveAssignments(String volunteerId) {
        return findAssignedDonations(volunteerId).size();
    }

    private static boolean releasesCapacity(
            DonationStatus expectedStatus,
            DonationStatus targetStatus) {
        return expectedStatus == DonationStatus.ASSIGNED
                && (targetStatus == DonationStatus.AVAILABLE
                || targetStatus == DonationStatus.CANCELLED)
                || expectedStatus == DonationStatus.PICKED_UP
                && targetStatus == DonationStatus.DISTRIBUTED;
    }

    private VolunteerProfile copy(VolunteerProfile source) {
        VolunteerProfile copy = new VolunteerProfile();
        copy.setVolunteerId(source.getVolunteerId());
        copy.setAvailable(source.isAvailable());
        copy.setServiceAreas(new ArrayList<>(source.getServiceAreas()));
        copy.setMaxActiveAssignments(source.getMaxActiveAssignments());
        copy.setActiveAssignments(source.getActiveAssignments());
        return copy;
    }

    private static String normalizeArea(String area) {
        return area.trim().toLowerCase(Locale.ROOT);
    }
}
