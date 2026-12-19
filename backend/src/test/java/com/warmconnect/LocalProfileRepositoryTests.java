package com.warmconnect;

import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.InMemoryDonationRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "spring.profiles.active=local")
class LocalProfileRepositoryTests {

    @Autowired
    private DonationRepository donationRepository;

    @Test
    void localProfileUsesInMemoryRepository() {
        Assertions.assertInstanceOf(
                InMemoryDonationRepository.class,
                donationRepository);
    }
}
