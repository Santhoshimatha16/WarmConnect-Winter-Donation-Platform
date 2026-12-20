package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Repository
@Profile("local")
public class InMemoryDonationRepository implements DonationRepository {

    private static final String RECORD_TYPE = "donation";
    private final ConcurrentHashMap<String, Donation> donations =
            new ConcurrentHashMap<>();
    private final LocalPersistenceStore persistenceStore;

    public InMemoryDonationRepository() {
        this(null);
    }

    @Autowired
    public InMemoryDonationRepository(LocalPersistenceStore persistenceStore) {
        this.persistenceStore = persistenceStore;
        if (persistenceStore != null) {
            persistenceStore.loadAll(RECORD_TYPE, Donation.class)
                    .forEach(donation -> donations.put(
                            donation.getDonationId(), donation));
        }
    }

    @Override
    public Donation save(Donation donation) {
        persist(donation);
        donations.put(donation.getDonationId(), donation);
        return donation;
    }

    @Override
    public Optional<Donation> findById(String donationId) {
        return Optional.ofNullable(donations.get(donationId));
    }

    @Override
    public Optional<Donation> attachImage(
            String donationId,
            String expectedDonorId,
            String imageKey) {
        AtomicReference<Donation> updated = new AtomicReference<>();
        donations.computeIfPresent(donationId, (id, donation) -> {
            if (donation.getImageKey() == null
                    && (expectedDonorId == null
                    || expectedDonorId.equals(donation.getDonorId()))) {
                donation.setImageKey(imageKey);
                updated.set(donation);
            }
            return donation;
        });
        persist(updated.get());
        return Optional.ofNullable(updated.get());
    }

    @Override
    public List<Donation> findByDonorId(String donorId) {
        return donations.values().stream()
                .filter(donation -> donorId.equals(donation.getDonorId()))
                .toList();
    }

    @Override
    public List<Donation> findAll() {
        return new ArrayList<>(donations.values());
    }

    @Override
    public Optional<Donation> updateDetails(
            String donationId,
            String expectedDonorId,
            String itemType,
            int quantity,
            String pickupLocation) {
        AtomicReference<Donation> updated = new AtomicReference<>();
        donations.computeIfPresent(donationId, (id, donation) -> {
            if (DonationStatus.AVAILABLE.name().equals(donation.getStatus())
                    && donation.getMatchedRequestId() == null
                    && (expectedDonorId == null
                    || expectedDonorId.equals(donation.getDonorId()))) {
                donation.setItemType(itemType);
                donation.setQuantity(quantity);
                donation.setPickupLocation(pickupLocation);
                updated.set(donation);
            }
            return donation;
        });
        persist(updated.get());
        return Optional.ofNullable(updated.get());
    }

    @Override
    public Optional<Donation> cancelAvailableDonation(String donationId, String donorId) {
        AtomicReference<Donation> cancelled = new AtomicReference<>();
        donations.computeIfPresent(donationId, (id, donation) -> {
            if (donorId.equals(donation.getDonorId())
                    && DonationStatus.AVAILABLE.name().equals(donation.getStatus())
                    && donation.getMatchedRequestId() == null) {
                donation.setStatus(DonationStatus.CANCELLED.name());
                cancelled.set(donation);
            }
            return donation;
        });
        persist(cancelled.get());
        return Optional.ofNullable(cancelled.get());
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
            if (expectedStatus.name().equals(donation.getStatus())
                    && (status != DonationStatus.CANCELLED
                    || donation.getMatchedRequestId() == null)) {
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
        persist(updated.get());
        return Optional.ofNullable(updated.get());
    }

    @Override
    public List<Donation> findAvailableForRequest(
            String itemType,
            int minimumQuantity) {
        String normalizedType = itemType.toUpperCase(Locale.ROOT);
        return donations.values().stream()
                .filter(donation -> DonationStatus.AVAILABLE.name()
                        .equals(donation.getStatus()))
                .filter(donation -> normalizedType.equals(donation.getItemType()))
                .filter(donation -> donation.getQuantity() >= minimumQuantity)
                .filter(donation -> donation.getMatchedRequestId() == null)
                .toList();
    }

    @Override
    public Optional<Donation> reserveForRequest(
            String donationId,
            String requestId,
            String itemType,
            int minimumQuantity) {
        String normalizedType = itemType.toUpperCase(Locale.ROOT);
        AtomicReference<Donation> reserved = new AtomicReference<>();
        donations.computeIfPresent(donationId, (id, donation) -> {
            if (DonationStatus.AVAILABLE.name().equals(donation.getStatus())
                    && normalizedType.equals(donation.getItemType())
                    && donation.getQuantity() >= minimumQuantity
                    && donation.getMatchedRequestId() == null) {
                donation.setMatchedRequestId(requestId);
                reserved.set(donation);
            }
            return donation;
        });
        persist(reserved.get());
        return Optional.ofNullable(reserved.get());
    }

    private void persist(Donation donation) {
        if (persistenceStore != null && donation != null) {
            persistenceStore.save(RECORD_TYPE, donation.getDonationId(), donation);
        }
    }
}
