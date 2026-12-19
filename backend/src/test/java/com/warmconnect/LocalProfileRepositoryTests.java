package com.warmconnect;

import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.BeneficiaryRequestRepository;
import com.warmconnect.repository.InMemoryBeneficiaryRequestRepository;
import com.warmconnect.repository.InMemoryDonationRepository;
import com.warmconnect.repository.InMemoryUserRepository;
import com.warmconnect.repository.UserRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(properties = "spring.profiles.active=local")
class LocalProfileRepositoryTests {

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        TestJwtKey.register(registry);
    }

    @Autowired
    private DonationRepository donationRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private BeneficiaryRequestRepository beneficiaryRequestRepository;

    @Test
    void localProfileUsesInMemoryRepository() {
        Assertions.assertInstanceOf(
                InMemoryDonationRepository.class,
                donationRepository);
        Assertions.assertInstanceOf(InMemoryUserRepository.class, userRepository);
        Assertions.assertInstanceOf(
                InMemoryBeneficiaryRequestRepository.class,
                beneficiaryRequestRepository);
    }
}
