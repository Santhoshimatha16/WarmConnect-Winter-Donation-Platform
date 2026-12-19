
package com.warmconnect.service;

import com.warmconnect.dto.DonationRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.repository.DonationRepository;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class DonationService {

    private final DonationRepository donationRepository;

    public DonationService(DonationRepository donationRepository) {
        this.donationRepository = donationRepository;
    }

    public Donation registerDonation(DonationRequest request) {

        Donation donation = new Donation();

        donation.setDonationId(UUID.randomUUID().toString());
        donation.setDonorName(request.donorName().trim());
        donation.setItemType(request.itemType().toUpperCase());
        donation.setQuantity(request.quantity());
        donation.setPickupLocation(request.pickupLocation().trim());

        donation.setVolunteerId(null);
        donation.setStatus("AVAILABLE");
        donation.setCreatedAt(Instant.now());

        return donationRepository.save(donation);
    }

    public List<Donation> getAllDonations() {
        return donationRepository.findAll();
    }
}
