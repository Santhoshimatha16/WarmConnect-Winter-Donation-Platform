package com.warmconnect.repository;

import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.Donation;
import com.warmconnect.model.Notification;
import com.warmconnect.model.NotificationType;
import com.warmconnect.model.RequestUrgency;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.model.VolunteerProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalPersistenceStoreTests {

    @TempDir
    Path temporaryDirectory;

    @Test
    void allRepositoryRecordsSurviveRecreatingThePersistenceStore() {
        String databasePath = temporaryDirectory.resolve("warmconnect")
                .toAbsolutePath()
                .toString()
                .replace('\\', '/');
        LocalPersistenceStore firstStore = createStore(databasePath);
        InMemoryUserRepository users = new InMemoryUserRepository(firstStore);
        InMemoryDonationRepository donations =
                new InMemoryDonationRepository(firstStore);
        InMemoryBeneficiaryRequestRepository requests =
                new InMemoryBeneficiaryRequestRepository(donations, firstStore);
        InMemoryVolunteerRepository volunteers =
                new InMemoryVolunteerRepository(donations, firstStore);
        InMemoryNotificationRepository notifications =
                new InMemoryNotificationRepository(firstStore);

        User user = new User();
        user.setUserId("user-1");
        user.setFullName("Local Donor");
        user.setEmail("donor@example.org");
        user.setPasswordHash("$2a$12$stored-hash");
        user.setPhone("+14155550123");
        user.setRole(UserRole.DONOR);
        user.setEnabled(true);
        user.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        users.save(user);

        Donation donation = new Donation();
        donation.setDonationId("donation-1");
        donation.setDonorId(user.getUserId());
        donation.setItemType("BLANKET");
        donation.setQuantity(2);
        donation.setPickupLocation("Local");
        donation.setStatus("AVAILABLE");
        donation.setCreatedAt(user.getCreatedAt());
        donations.save(donation);

        BeneficiaryRequest request = new BeneficiaryRequest();
        request.setRequestId("request-1");
        request.setBeneficiaryId("beneficiary-1");
        request.setItemType("BLANKET");
        request.setQuantity(1);
        request.setDeliveryLocation("Local");
        request.setUrgency(RequestUrgency.LOW);
        request.setStatus(BeneficiaryRequestStatus.PENDING);
        request.setCreatedAt(user.getCreatedAt());
        request.setUpdatedAt(user.getCreatedAt());
        requests.save(request);

        VolunteerProfile profile = new VolunteerProfile();
        profile.setVolunteerId("volunteer-1");
        profile.setAvailable(true);
        profile.setServiceAreas(List.of("Local"));
        profile.setMaxActiveAssignments(3);
        volunteers.createProfile(profile);

        Notification notification = new Notification();
        notification.setNotificationId("notification-1");
        notification.setRecipientId(user.getUserId());
        notification.setType(NotificationType.DONATION_CREATED);
        notification.setTitle("Donation saved");
        notification.setMessage("Your donation was created.");
        notification.setCreatedAt(user.getCreatedAt());
        assertTrue(notifications.createIfAbsent(notification));

        LocalPersistenceStore recreatedStore = createStore(databasePath);
        User restored = new InMemoryUserRepository(recreatedStore)
                .findByEmail(user.getEmail())
                .orElseThrow();
        assertEquals(user.getEmail(), restored.getEmail());
        assertEquals(user.getPasswordHash(), restored.getPasswordHash());
        assertEquals(user.getCreatedAt(), restored.getCreatedAt());
        assertEquals(
                donation.getDonationId(),
                new InMemoryDonationRepository(recreatedStore)
                        .findById(donation.getDonationId())
                        .orElseThrow()
                        .getDonationId());
        InMemoryDonationRepository restoredDonations =
                new InMemoryDonationRepository(recreatedStore);
        assertEquals(
                request.getRequestId(),
                new InMemoryBeneficiaryRequestRepository(
                        restoredDonations, recreatedStore)
                        .findById(request.getRequestId())
                        .orElseThrow()
                        .getRequestId());
        assertEquals(
                profile.getVolunteerId(),
                new InMemoryVolunteerRepository(
                        restoredDonations, recreatedStore)
                        .findProfile(profile.getVolunteerId())
                        .orElseThrow()
                        .getVolunteerId());
        assertEquals(1, new InMemoryNotificationRepository(recreatedStore)
                .findByRecipientId(user.getUserId()).size());
    }

    private LocalPersistenceStore createStore(String databasePath) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.h2.Driver");
        dataSource.setUrl("jdbc:h2:file:" + databasePath + ";DB_CLOSE_ON_EXIT=FALSE");
        dataSource.setUsername("sa");
        dataSource.setPassword("");
        return new LocalPersistenceStore(
                new JdbcTemplate(dataSource));
    }
}
