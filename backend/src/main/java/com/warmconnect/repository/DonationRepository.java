
package com.warmconnect.repository;

import com.warmconnect.model.Donation;
import java.util.List;
import java.util.Optional;

public interface DonationRepository {

    Donation save(Donation donation);

    Optional<Donation> findById(String donationId);

    List<Donation> findAll();
}
