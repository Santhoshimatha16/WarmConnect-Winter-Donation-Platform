package com.warmconnect;

import com.warmconnect.repository.DynamoDBDonationRepository;
import com.warmconnect.repository.DynamoDBUserRepository;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.UserRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
class BackendApplicationTests {

	@DynamicPropertySource
	static void jwtProperties(DynamicPropertyRegistry registry) {
		TestJwtKey.register(registry);
	}

	@Autowired
	private DonationRepository donationRepository;
	@Autowired
	private UserRepository userRepository;

	@Test
	void contextLoads() {
		Assertions.assertInstanceOf(
				DynamoDBDonationRepository.class,
				donationRepository);
		Assertions.assertInstanceOf(
				DynamoDBUserRepository.class,
				userRepository);
	}

}
