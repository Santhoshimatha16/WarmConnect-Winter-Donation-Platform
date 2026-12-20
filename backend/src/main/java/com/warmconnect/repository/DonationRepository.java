
package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;

import java.util.List;
import java.util.Optional;

public interface DonationRepository {

    Donation save(Donation donation);

    Optional<Donation> findById(String donationId);

    Optional<Donation> attachImage(String donationId, String expectedDonorId, String imageKey);

    List<Donation> findByDonorId(String donorId);

    List<Donation> findAll();

    Optional<Donation> updateDetails(
            String donationId,
            String expectedDonorId,
            String itemType,
            int quantity,
            String pickupLocation);

    Optional<Donation> cancelAvailableDonation(String donationId, String donorId);

    Optional<Donation> updateStatus(
            String donationId,
            DonationStatus expectedStatus,
            DonationStatus status,
            String volunteerId,
            boolean clearVolunteerId);

    List<Donation> findAvailableForRequest(String itemType, int minimumQuantity);

    Optional<Donation> reserveForRequest(
            String donationId,
            String requestId,
            String itemType,
            int minimumQuantity);
}
