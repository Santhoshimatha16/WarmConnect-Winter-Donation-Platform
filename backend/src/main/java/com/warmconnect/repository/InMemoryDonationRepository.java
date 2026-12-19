package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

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
}
