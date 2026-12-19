package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.VolunteerProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InMemoryVolunteerRepositoryTest {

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
}
