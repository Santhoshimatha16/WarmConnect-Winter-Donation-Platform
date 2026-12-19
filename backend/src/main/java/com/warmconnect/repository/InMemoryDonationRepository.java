package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Repository
@Profile("local")
public class InMemoryDonationRepository implements DonationRepository {

    private final ConcurrentHashMap<String, Donation> donations =
            new ConcurrentHashMap<>();

    @Override
    public Donation save(Donation donation) {
        donations.put(donation.getDonationId(), donation);
        return donation;
    }

    @Override
    public Optional<Donation> findById(String donationId) {
        return Optional.ofNullable(donations.get(donationId));
    }

    @Override
    public List<Donation> findAll() {
        return new ArrayList<>(donations.values());
    }

    @Override
    public Optional<Donation> updateDetails(
            String donationId,
            String donorName,
            String itemType,
            int quantity,
            String pickupLocation) {
        return Optional.ofNullable(donations.computeIfPresent(
                donationId,
                (id, donation) -> {
                    donation.setDonorName(donorName);
                    donation.setItemType(itemType);
                    donation.setQuantity(quantity);
                    donation.setPickupLocation(pickupLocation);
                    return donation;
                }));
    }

    @Override
    public Optional<Donation> updateStatus(
            String donationId,
            DonationStatus expectedStatus,
            DonationStatus status,
            String volunteerId,
            boolean clearVolunteerId) {
        if (!expectedStatus.canTransitionTo(status, volunteerId, clearVolunteerId)) {
            return Optional.empty();
        }

        AtomicReference<Donation> updated = new AtomicReference<>();
        donations.computeIfPresent(donationId, (id, donation) -> {
            if (expectedStatus.name().equals(donation.getStatus())) {
                donation.setStatus(status.name());
                if (volunteerId != null) {
                    donation.setVolunteerId(volunteerId);
                } else if (clearVolunteerId) {
                    donation.setVolunteerId(null);
                }
                updated.set(donation);
            }
            return donation;
        });
        return Optional.ofNullable(updated.get());
    }
}
