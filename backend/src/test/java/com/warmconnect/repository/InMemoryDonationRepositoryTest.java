package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryDonationRepositoryTest {

    @Test
    void updateDetailsPreservesNonEditableFields() {
        InMemoryDonationRepository repository = new InMemoryDonationRepository();
        Donation donation = donation("donation-1", "ASSIGNED", "volunteer-1");
        repository.save(donation);

        Donation updated = repository.updateDetails(
                "donation-1", "New donor", "JACKET", 5, "New pickup").orElseThrow();

        assertEquals("New donor", updated.getDonorName());
        assertEquals("JACKET", updated.getItemType());
        assertEquals(5, updated.getQuantity());
        assertEquals("New pickup", updated.getPickupLocation());
        assertEquals("donation-1", updated.getDonationId());
        assertEquals("ASSIGNED", updated.getStatus());
        assertEquals("volunteer-1", updated.getVolunteerId());
        assertEquals(donation.getCreatedAt(), updated.getCreatedAt());
    }

    @Test
    void statusUpdatesSetAndClearVolunteerAsSpecified() {
        InMemoryDonationRepository repository = new InMemoryDonationRepository();
        repository.save(donation("donation-1", "AVAILABLE", null));

        Donation assigned = repository.updateStatus(
                "donation-1",
                DonationStatus.AVAILABLE,
                DonationStatus.ASSIGNED,
                "volunteer-1",
                false).orElseThrow();
        assertEquals("ASSIGNED", assigned.getStatus());
        assertEquals("volunteer-1", assigned.getVolunteerId());

        Donation available = repository.updateStatus(
                "donation-1",
                DonationStatus.ASSIGNED,
                DonationStatus.AVAILABLE,
                null,
                true).orElseThrow();

        assertEquals("AVAILABLE", available.getStatus());
        assertNull(available.getVolunteerId());
    }

    @Test
    void statusUpdateRejectsStaleExpectedStatusAndMissingDonation() {
        InMemoryDonationRepository repository = new InMemoryDonationRepository();
        repository.save(donation("donation-1", "AVAILABLE", null));

        assertTrue(repository.updateStatus(
                "donation-1",
                DonationStatus.ASSIGNED,
                DonationStatus.PICKED_UP,
                null,
                false).isEmpty());
        assertTrue(repository.updateStatus(
                "donation-1",
                DonationStatus.AVAILABLE,
                DonationStatus.PICKED_UP,
                null,
                false).isEmpty());
        assertTrue(repository.updateDetails(
                "missing", "Donor", "BLANKET", 1, "Pickup").isEmpty());
        assertFalse(repository.findById("donation-1").isEmpty());
    }

    private static Donation donation(String id, String status, String volunteerId) {
        Donation donation = new Donation();
        donation.setDonationId(id);
        donation.setDonorName("Donor");
        donation.setItemType("BLANKET");
        donation.setQuantity(2);
        donation.setPickupLocation("Pickup");
        donation.setVolunteerId(volunteerId);
        donation.setStatus(status);
        donation.setCreatedAt(Instant.parse("2026-12-19T10:00:00Z"));
        return donation;
    }
}
