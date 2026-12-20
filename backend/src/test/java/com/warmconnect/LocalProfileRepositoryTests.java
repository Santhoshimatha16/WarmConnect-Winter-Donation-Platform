package com.warmconnect;

import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.BeneficiaryRequestRepository;
import com.warmconnect.repository.InMemoryBeneficiaryRequestRepository;
import com.warmconnect.repository.InMemoryDonationRepository;
import com.warmconnect.repository.LocalPersistenceStore;
import com.warmconnect.repository.InMemoryUserRepository;
import com.warmconnect.repository.UserRepository;
import com.warmconnect.service.image.ImageStorageService;
import com.warmconnect.service.image.LocalFileImageStorageService;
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
        registry.add(
                "spring.datasource.url",
                () -> "jdbc:h2:mem:warmconnect-local-profile;DB_CLOSE_DELAY=-1");
    }

    @Autowired
    private DonationRepository donationRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private BeneficiaryRequestRepository beneficiaryRequestRepository;
    @Autowired
    private LocalPersistenceStore persistenceStore;
    @Autowired
    private ImageStorageService imageStorageService;

    @Test
    void localProfileUsesPersistentLocalRepositoriesAndImageStorage() {
        Assertions.assertInstanceOf(
                InMemoryDonationRepository.class,
                donationRepository);
        Assertions.assertInstanceOf(InMemoryUserRepository.class, userRepository);
        Assertions.assertInstanceOf(
                InMemoryBeneficiaryRequestRepository.class,
                beneficiaryRequestRepository);
        Assertions.assertNotNull(persistenceStore);
        Assertions.assertInstanceOf(
                LocalFileImageStorageService.class,
                imageStorageService);
    }
}
