package com.warmconnect.service;

import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.Donation;
import com.warmconnect.model.Notification;
import com.warmconnect.model.NotificationType;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.InMemoryBeneficiaryRequestRepository;
import com.warmconnect.repository.InMemoryDonationRepository;
import com.warmconnect.repository.InMemoryNotificationRepository;
import com.warmconnect.repository.InMemoryUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificationServiceTest {

    private InMemoryNotificationRepository notificationRepository;
    private InMemoryUserRepository userRepository;
    private InMemoryDonationRepository donationRepository;
    private InMemoryBeneficiaryRequestRepository requestRepository;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        notificationRepository = new InMemoryNotificationRepository();
        userRepository = new InMemoryUserRepository();
        donationRepository = new InMemoryDonationRepository();
        requestRepository = new InMemoryBeneficiaryRequestRepository(donationRepository);
        service = new NotificationService(
                notificationRepository,
                userRepository,
                donationRepository,
                requestRepository);
    }

    @Test
    void lifecycleNotificationsAreDeduplicatedAndRecipientIsolated() {
        User admin = saveUser(UserRole.ADMIN, true);
        User disabledAdmin = saveUser(UserRole.ADMIN, false);
        User donor = saveUser(UserRole.DONOR, true);
        User volunteer = saveUser(UserRole.VOLUNTEER, true);
        User beneficiary = saveUser(UserRole.BENEFICIARY, true);

        Donation donation = new Donation();
        donation.setDonationId("don-1");
        donation.setDonorId(donor.getUserId());
        donation.setVolunteerId(volunteer.getUserId());
        donation.setItemType("BLANKET");
        donation.setQuantity(2);
        donation.setPickupLocation("North");
        donation.setStatus("ASSIGNED");
        donation.setPickupScheduledAt(Instant.parse("2030-01-01T10:00:00Z"));
        donation.setPickupScheduleStatus(PickupScheduleStatus.SCHEDULED);
        donation.setMatchedRequestId("req-1");
        donationRepository.save(donation);

        BeneficiaryRequest request = new BeneficiaryRequest();
        request.setRequestId("req-1");
        request.setBeneficiaryId(beneficiary.getUserId());
        request.setItemType("BLANKET");
        request.setQuantity(2);
        request.setStatus(BeneficiaryRequestStatus.APPROVED);
        request.setMatchedDonationId("don-1");
        requestRepository.save(request);

        service.donationCreated(donation);
        service.donationCreated(donation);
        service.volunteerAssigned(donation);
        service.volunteerAssigned(donation);
        service.pickupScheduled("don-1");
        service.pickupScheduled("don-1");
        service.donationDistributed(donation);
        service.donationDistributed(donation);

        assertEquals(1, service.getUnreadCount(admin.getUserId()));
        assertEquals(0, service.getUnreadCount(disabledAdmin.getUserId()));
        assertEquals(4, service.getUnreadCount(donor.getUserId()));
        assertEquals(2, service.getUnreadCount(volunteer.getUserId()));
        assertEquals(1, service.getUnreadCount(beneficiary.getUserId()));
        assertEquals(
                NotificationType.DONATION_DISTRIBUTED,
                service.listOwnNotifications(beneficiary.getUserId()).get(0).type());
    }

    @Test
    void markReadIsIdempotentAndEnforcesRecipientOwnership() {
        User donor = saveUser(UserRole.DONOR, true);
        User other = saveUser(UserRole.DONOR, true);

        Donation donation = new Donation();
        donation.setDonationId("don-2");
        donation.setDonorId(donor.getUserId());
        donation.setItemType("JACKET");
        service.donationCreated(donation);

        String notificationId = service.listOwnNotifications(donor.getUserId())
                .get(0).notificationId();

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.markRead(other.getUserId(), notificationId));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());

        var first = service.markRead(donor.getUserId(), notificationId);
        var second = service.markRead(donor.getUserId(), notificationId);
        assertTrue(first.read());
        assertEquals(first.readAt(), second.readAt());
        assertEquals(0, service.getUnreadCount(donor.getUserId()));
        assertEquals(0, service.markAllRead(donor.getUserId()));
    }

    @Test
    void markAllReadCountsOnlyPreviouslyUnreadNotifications() {
        User donor = saveUser(UserRole.DONOR, true);
        Notification n1 = new Notification();
        n1.setNotificationId("n1");
        n1.setRecipientId(donor.getUserId());
        n1.setType(NotificationType.DONATION_CREATED);
        n1.setTitle("One");
        n1.setMessage("First");
        n1.setCreatedAt(Instant.parse("2026-01-01T10:00:00Z"));
        Notification n2 = new Notification();
        n2.setNotificationId("n2");
        n2.setRecipientId(donor.getUserId());
        n2.setType(NotificationType.VOLUNTEER_ASSIGNED);
        n2.setTitle("Two");
        n2.setMessage("Second");
        n2.setCreatedAt(Instant.parse("2026-01-01T11:00:00Z"));
        notificationRepository.createIfAbsent(n1);
        notificationRepository.createIfAbsent(n2);

        service.markRead(donor.getUserId(), "n1");
        assertEquals(1, service.markAllRead(donor.getUserId()));
        assertEquals(0, service.getUnreadCount(donor.getUserId()));
        assertFalse(service.listOwnNotifications(donor.getUserId()).stream()
                .anyMatch(item -> !item.read()));
    }

    private User saveUser(UserRole role, boolean enabled) {
        User user = new User();
        user.setUserId(UUID.randomUUID().toString());
        user.setFullName("Test User");
        user.setEmail("user-" + UUID.randomUUID() + "@example.org");
        user.setPasswordHash("hash");
        user.setPhone("+14155550123");
        user.setRole(role);
        user.setEnabled(enabled);
        user.setCreatedAt(Instant.now());
        return userRepository.save(user);
    }
}
