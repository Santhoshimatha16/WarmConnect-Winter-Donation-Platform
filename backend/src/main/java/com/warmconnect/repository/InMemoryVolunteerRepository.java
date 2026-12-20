package com.warmconnect.repository;

import com.warmconnect.exception.VolunteerConflictException;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.model.VolunteerProfile;
import com.warmconnect.util.LocationTextMatcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

@Repository
@Profile("local")
public class InMemoryVolunteerRepository implements VolunteerRepository {

    private static final String RECORD_TYPE = "volunteer-profile";
    private final DonationRepository donationRepository;
    private final ConcurrentHashMap<String, VolunteerProfile> profiles =
            new ConcurrentHashMap<>();
    private final LocalPersistenceStore persistenceStore;

    public InMemoryVolunteerRepository(DonationRepository donationRepository) {
        this(donationRepository, null);
    }

    @Autowired
    public InMemoryVolunteerRepository(
            DonationRepository donationRepository,
            LocalPersistenceStore persistenceStore) {
        this.donationRepository = donationRepository;
        this.persistenceStore = persistenceStore;
        if (persistenceStore != null) {
            persistenceStore.loadAll(RECORD_TYPE, VolunteerProfile.class)
                    .forEach(profile -> {
                        int activeAssignments = (int) donationRepository.findAll().stream()
                                .filter(donation -> profile.getVolunteerId()
                                        .equals(donation.getVolunteerId()))
                                .filter(donation ->
                                        DonationStatus.ASSIGNED.name().equals(
                                                donation.getStatus())
                                                || DonationStatus.PICKED_UP.name().equals(
                                                        donation.getStatus()))
                                .count();
                        profile.setActiveAssignments(activeAssignments);
                        profiles.put(profile.getVolunteerId(), profile);
                        persist(profile);
                    });
        }
    }

    @Override
    public synchronized VolunteerProfile createProfile(VolunteerProfile profile) {
        if (profiles.containsKey(profile.getVolunteerId())) {
            throw new VolunteerConflictException("Volunteer profile already exists");
        }
        persist(profile);
        profiles.put(profile.getVolunteerId(), copy(profile));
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
        persist(current);
        return Optional.of(copy(current));
    }

    @Override
    public synchronized List<VolunteerProfile> findAllProfiles() {
        return profiles.values().stream().map(this::copy).toList();
    }

    @Override
    public synchronized List<VolunteerProfile> findEligibleProfiles(String pickupLocation) {
        return profiles.values().stream()
                .filter(VolunteerProfile::isAvailable)
                .filter(profile -> profile.getActiveAssignments()
                        < profile.getMaxActiveAssignments())
                .filter(profile -> LocationTextMatcher.servesArea(
                        profile.getServiceAreas(), pickupLocation))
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
                        .noneMatch(area -> LocationTextMatcher.matches(area, pickupLocation))) {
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
        if (donation.isPresent()) {
            persist(profile);
        }
        return donation;
    }

    @Override
    public synchronized Optional<Donation> transitionDonation(
            String donationId,
            String volunteerId,
            DonationStatus expectedStatus,
            DonationStatus targetStatus,
            boolean clearVolunteerId) {
        return transitionDonation(
                donationId,
                volunteerId,
                expectedStatus,
                targetStatus,
                clearVolunteerId,
                null,
                null);
    }

    @Override
    public synchronized Optional<Donation> transitionDonation(
            String donationId,
            String volunteerId,
            DonationStatus expectedStatus,
            DonationStatus targetStatus,
            boolean clearVolunteerId,
            Instant expectedPickupScheduledAt,
            PickupScheduleStatus expectedPickupScheduleStatus) {
        if (!expectedStatus.canTransitionTo(targetStatus)
                || (clearVolunteerId
                && !(expectedStatus == DonationStatus.ASSIGNED
                && targetStatus == DonationStatus.AVAILABLE))) {
            return Optional.empty();
        }

        Optional<Donation> currentDonation = donationRepository.findById(donationId);
        if (currentDonation.isEmpty()
                || !volunteerId.equals(currentDonation.get().getVolunteerId())
                || !java.util.Objects.equals(
                        expectedPickupScheduledAt,
                        currentDonation.get().getPickupScheduledAt())
                || !java.util.Objects.equals(
                        expectedPickupScheduleStatus,
                        currentDonation.get().getPickupScheduleStatus())) {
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
        if (updated.isPresent() && isActiveSchedule(currentDonation.get())) {
            updated.get().setPickupScheduleStatus(
                    targetStatus == DonationStatus.PICKED_UP
                            ? PickupScheduleStatus.COMPLETED
                            : PickupScheduleStatus.CANCELLED);
            donationRepository.save(updated.get());
        }
        if (updated.isPresent() && releasesCapacity) {
            profile.setActiveAssignments(profile.getActiveAssignments() - 1);
            persist(profile);
        }
        return updated;
    }

    @Override
    public synchronized Optional<Donation> schedulePickup(
            String donationId,
            String volunteerId,
            Instant scheduledAt,
            String pickupLocation) {
        if (scheduledAt == null
                || scheduledAt.getEpochSecond() % 60 != 0
                || scheduledAt.getNano() != 0
                || pickupLocation == null
                || pickupLocation.isBlank()) {
            return Optional.empty();
        }
        VolunteerProfile profile = profiles.get(volunteerId);
        Optional<Donation> candidate = donationRepository.findById(donationId);
        if (profile == null || candidate.isEmpty()) {
            return Optional.empty();
        }

        Donation donation = candidate.get();
        if (!volunteerId.equals(donation.getVolunteerId())
                || !DonationStatus.ASSIGNED.name().equals(donation.getStatus())
                || !java.util.Objects.equals(pickupLocation, donation.getPickupLocation())
                || (donation.getPickupScheduledAt() != null
                && donation.getPickupScheduleStatus() != PickupScheduleStatus.CANCELLED)
                || hasOverlappingSchedule(volunteerId, donationId, scheduledAt)) {
            return Optional.empty();
        }

        donation.setPickupScheduledAt(scheduledAt);
        donation.setPickupScheduleStatus(PickupScheduleStatus.SCHEDULED);
        donationRepository.save(donation);
        return Optional.of(donation);
    }

    @Override
    public synchronized Optional<Donation> transitionPickupSchedule(
            String donationId,
            String volunteerId,
            Instant scheduledAt,
            PickupScheduleStatus expectedStatus,
            PickupScheduleStatus targetStatus) {
        Optional<Donation> current = donationRepository.findById(donationId);
        if (current.isEmpty()) {
            return Optional.empty();
        }
        Donation donation = current.get();
        if (!volunteerId.equals(donation.getVolunteerId())
                || !DonationStatus.ASSIGNED.name().equals(donation.getStatus())
                || !scheduledAt.equals(donation.getPickupScheduledAt())
                || donation.getPickupScheduleStatus() != expectedStatus
                || !isValidScheduleTransition(expectedStatus, targetStatus)) {
            return Optional.empty();
        }

        if (targetStatus == PickupScheduleStatus.IN_PROGRESS) {
            donation.setPickupScheduleStatus(targetStatus);
            donationRepository.save(donation);
            return Optional.of(donation);
        }

        Optional<Donation> pickedUp = donationRepository.updateStatus(
                donationId,
                DonationStatus.ASSIGNED,
                DonationStatus.PICKED_UP,
                null,
                false);
        pickedUp.ifPresent(updated ->
                updated.setPickupScheduleStatus(PickupScheduleStatus.COMPLETED));
        pickedUp.ifPresent(donationRepository::save);
        return pickedUp;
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
    public synchronized List<Donation> findDonationsByVolunteerId(String volunteerId) {
        return donationRepository.findAll().stream()
                .filter(donation -> volunteerId.equals(donation.getVolunteerId()))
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

    private boolean hasOverlappingSchedule(
            String volunteerId,
            String ignoredDonationId,
            Instant scheduledAt) {
        Instant proposedEnd = scheduledAt.plus(Duration.ofHours(1));
        return donationRepository.findAll().stream()
                .filter(donation -> !ignoredDonationId.equals(donation.getDonationId()))
                .filter(donation -> volunteerId.equals(donation.getVolunteerId()))
                .filter(InMemoryVolunteerRepository::isActiveSchedule)
                .map(Donation::getPickupScheduledAt)
                .anyMatch(existingStart -> existingStart.isBefore(proposedEnd)
                        && scheduledAt.isBefore(existingStart.plus(Duration.ofHours(1))));
    }

    private static boolean isActiveSchedule(Donation donation) {
        return donation.getPickupScheduledAt() != null
                && (donation.getPickupScheduleStatus() == PickupScheduleStatus.SCHEDULED
                || donation.getPickupScheduleStatus() == PickupScheduleStatus.IN_PROGRESS);
    }

    private static boolean isValidScheduleTransition(
            PickupScheduleStatus expectedStatus,
            PickupScheduleStatus targetStatus) {
        return expectedStatus == PickupScheduleStatus.SCHEDULED
                        && targetStatus == PickupScheduleStatus.IN_PROGRESS
                || expectedStatus == PickupScheduleStatus.IN_PROGRESS
                        && targetStatus == PickupScheduleStatus.COMPLETED;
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

    private void persist(VolunteerProfile profile) {
        if (persistenceStore != null) {
            persistenceStore.save(RECORD_TYPE, profile.getVolunteerId(), profile);
        }
    }
}
