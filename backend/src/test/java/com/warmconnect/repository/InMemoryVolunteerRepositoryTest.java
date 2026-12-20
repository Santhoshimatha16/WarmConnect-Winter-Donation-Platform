package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.model.VolunteerProfile;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InMemoryVolunteerRepositoryTest {

    @Test
    void pickupSchedulesReserveOneHourAndCompleteDonationLifecycle() {
        InMemoryDonationRepository donations = new InMemoryDonationRepository();
        InMemoryVolunteerRepository repository = new InMemoryVolunteerRepository(donations);
        repository.createProfile(profile("volunteer-1", 2, 0));
        donations.save(assignedDonation("donation-1", "volunteer-1"));
        donations.save(assignedDonation("donation-2", "volunteer-1"));
        Instant start = Instant.now().plusSeconds(7200).truncatedTo(ChronoUnit.MINUTES);

        assertTrue(repository.schedulePickup(
                "donation-1", "volunteer-1", start, "North").isPresent());
        assertFalse(repository.schedulePickup(
                "donation-2", "volunteer-1", start.plusSeconds(59 * 60), "North").isPresent());
        assertTrue(repository.schedulePickup(
                "donation-2", "volunteer-1", start.plusSeconds(60 * 60), "North").isPresent());

        assertTrue(repository.transitionPickupSchedule(
                "donation-1",
                "volunteer-1",
                start,
                PickupScheduleStatus.SCHEDULED,
                PickupScheduleStatus.IN_PROGRESS).isPresent());
        Donation completed = repository.transitionPickupSchedule(
                "donation-1",
                "volunteer-1",
                start,
                PickupScheduleStatus.IN_PROGRESS,
                PickupScheduleStatus.COMPLETED).orElseThrow();

        assertEquals(DonationStatus.PICKED_UP.name(), completed.getStatus());
        assertEquals(PickupScheduleStatus.COMPLETED, completed.getPickupScheduleStatus());
    }

    @Test
    void concurrentOverlappingSchedulesAllowOnlyOneReservationAndCancellationReleasesSlots()
            throws Exception {
        InMemoryDonationRepository donations = new InMemoryDonationRepository();
        InMemoryVolunteerRepository repository = new InMemoryVolunteerRepository(donations);
        repository.createProfile(profile("volunteer-1", 2, 1));
        donations.save(assignedDonation("donation-1", "volunteer-1"));
        donations.save(assignedDonation("donation-2", "volunteer-1"));
        Instant start = Instant.now().plusSeconds(7200).truncatedTo(ChronoUnit.MINUTES);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch startTogether = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> schedule(
                    repository, "donation-1", start, ready, startTogether));
            var second = executor.submit(() -> schedule(
                    repository, "donation-2", start, ready, startTogether));
            ready.await();
            startTogether.countDown();

            int scheduled = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);
            assertEquals(1, scheduled);
            String scheduledDonationId = donations.findAll().stream()
                    .filter(donation -> donation.getPickupScheduleStatus()
                            == PickupScheduleStatus.SCHEDULED)
                    .findFirst()
                    .orElseThrow()
                    .getDonationId();
            assertTrue(repository.transitionDonation(
                    scheduledDonationId,
                    "volunteer-1",
                    DonationStatus.ASSIGNED,
                    DonationStatus.AVAILABLE,
                    true,
                    start,
                    PickupScheduleStatus.SCHEDULED).isPresent());

            String otherDonationId = scheduledDonationId.equals("donation-1")
                    ? "donation-2"
                    : "donation-1";
            donations.save(assignedDonation(otherDonationId, "volunteer-1"));
            assertTrue(repository.schedulePickup(
                    otherDonationId, "volunteer-1", start, "North").isPresent());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentAssignmentsCannotExceedVolunteerCapacity() throws Exception {
        DonationRepository donationRepository = mock(DonationRepository.class);
        when(donationRepository.updateStatus(
                anyString(),
                any(DonationStatus.class),
                any(DonationStatus.class),
                anyString(),
                anyBoolean()))
                .thenAnswer(invocation -> {
                    Donation donation = new Donation();
                    donation.setDonationId(invocation.getArgument(0));
                    donation.setStatus(DonationStatus.ASSIGNED.name());
                    donation.setVolunteerId(invocation.getArgument(3));
                    return java.util.Optional.of(donation);
                });

        InMemoryVolunteerRepository repository =
                new InMemoryVolunteerRepository(donationRepository);
        VolunteerProfile profile = new VolunteerProfile();
        profile.setVolunteerId("volunteer-1");
        profile.setAvailable(true);
        profile.setServiceAreas(List.of("north"));
        profile.setMaxActiveAssignments(1);
        profile.setActiveAssignments(0);
        repository.createProfile(profile);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> assign(
                    repository, "donation-1", ready, start));
            var second = executor.submit(() -> assign(
                    repository, "donation-2", ready, start));
            ready.await();
            start.countDown();

            int successfulAssignments = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);

            assertEquals(1, successfulAssignments);
            assertEquals(1, repository.findProfile("volunteer-1")
                    .orElseThrow().getActiveAssignments());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void eligibleDiscoveryMatchesNormalizedAreaPhrasesInsidePickupText() {
        InMemoryVolunteerRepository repository =
                new InMemoryVolunteerRepository(mock(DonationRepository.class));
        VolunteerProfile matching = profile("volunteer-1", 3, 0);
        matching.setServiceAreas(List.of("north shore"));
        repository.createProfile(matching);
        VolunteerProfile unrelated = profile("volunteer-2", 3, 0);
        unrelated.setServiceAreas(List.of("york"));
        repository.createProfile(unrelated);

        List<VolunteerProfile> eligible =
                repository.findEligibleProfiles("42 Main Road, NORTH-SHORE");

        assertEquals(List.of("volunteer-1"),
                eligible.stream().map(VolunteerProfile::getVolunteerId).toList());
    }

    private static boolean assign(
            InMemoryVolunteerRepository repository,
            String donationId,
            CountDownLatch ready,
            CountDownLatch start) throws InterruptedException {
        ready.countDown();
        start.await();
        return repository.assignDonation(
                donationId, "volunteer-1", "North").isPresent();
    }

    private static boolean schedule(
            InMemoryVolunteerRepository repository,
            String donationId,
            Instant start,
            CountDownLatch ready,
            CountDownLatch startTogether) throws InterruptedException {
        ready.countDown();
        startTogether.await();
        return repository.schedulePickup(
                donationId, "volunteer-1", start, "North").isPresent();
    }

    private static VolunteerProfile profile(String volunteerId, int capacity, int active) {
        VolunteerProfile profile = new VolunteerProfile();
        profile.setVolunteerId(volunteerId);
        profile.setAvailable(true);
        profile.setServiceAreas(List.of("north"));
        profile.setMaxActiveAssignments(capacity);
        profile.setActiveAssignments(active);
        return profile;
    }

    private static Donation assignedDonation(String donationId, String volunteerId) {
        Donation donation = new Donation();
        donation.setDonationId(donationId);
        donation.setVolunteerId(volunteerId);
        donation.setItemType("BLANKET");
        donation.setQuantity(1);
        donation.setPickupLocation("North");
        donation.setStatus(DonationStatus.ASSIGNED.name());
        return donation;
    }
}
