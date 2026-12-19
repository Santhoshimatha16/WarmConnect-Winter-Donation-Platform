package com.warmconnect;

import com.warmconnect.repository.DynamoDBDonationRepository;
import com.warmconnect.repository.DonationRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class BackendApplicationTests {

	@Autowired
	private DonationRepository donationRepository;

	@Test
	void contextLoads() {
		Assertions.assertInstanceOf(
				DynamoDBDonationRepository.class,
				donationRepository);
	}

}
