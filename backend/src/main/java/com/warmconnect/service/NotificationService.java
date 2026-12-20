package com.warmconnect.service;

import com.warmconnect.dto.NotificationResponse;
import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.model.Notification;
import com.warmconnect.model.NotificationType;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.BeneficiaryRequestRepository;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.NotificationRepository;
import com.warmconnect.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final DonationRepository donationRepository;
    private final BeneficiaryRequestRepository requestRepository;

    public NotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            DonationRepository donationRepository,
            BeneficiaryRequestRepository requestRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.donationRepository = donationRepository;
        this.requestRepository = requestRepository;
    }

    public List<NotificationResponse> listOwnNotifications(String recipientId) {
        return notificationRepository.findByRecipientId(recipientId).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    public int getUnreadCount(String recipientId) {
        return notificationRepository.countUnread(recipientId);
    }

    public NotificationResponse markRead(String recipientId, String notificationId) {
        Notification notification = notificationRepository.markRead(
                        recipientId, notificationId, Instant.now())
                .or(() -> notificationRepository.findByRecipientIdAndNotificationId(
                        recipientId, notificationId))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Notification not found"));
        return NotificationResponse.from(notification);
    }

    public int markAllRead(String recipientId) {
        Instant readAt = Instant.now();
        int markedRead = 0;
        for (Notification notification : notificationRepository.findByRecipientId(recipientId)) {
            if (notification.getReadAt() == null
                    && notificationRepository.markRead(
                            recipientId, notification.getNotificationId(), readAt).isPresent()) {
                markedRead++;
            }
        }
        return markedRead;
    }

    public void donationCreated(Donation donation) {
        String eventKey = "donation-created:" + donation.getDonationId();
        notifyUser(
                donation.getDonorId(),
                NotificationType.DONATION_CREATED,
                "Donation created",
                "Your " + donation.getItemType().toLowerCase(Locale.ROOT)
                        + " donation has been created.",
                "DONATION",
                donation.getDonationId(),
                eventKey);
        notifyAdmins(
                NotificationType.DONATION_CREATED,
                "New donation",
                "A new donation is available in the admin dashboard.",
                "DONATION",
                donation.getDonationId(),
                eventKey);
    }

    public void volunteerAssigned(Donation donation) {
        if (donation.getVolunteerId() == null || donation.getVolunteerId().isBlank()) {
            return;
        }
        String eventKey = "volunteer-assigned:" + donation.getDonationId()
                + ":" + donation.getVolunteerId();
        notifyUser(
                donation.getDonorId(),
                NotificationType.VOLUNTEER_ASSIGNED,
                "Volunteer assigned",
                "A volunteer has been assigned to your donation.",
                "DONATION",
                donation.getDonationId(),
                eventKey);
        notifyUser(
                donation.getVolunteerId(),
                NotificationType.VOLUNTEER_ASSIGNED,
                "New donation assignment",
                "You have been assigned a " + donation.getItemType().toLowerCase(Locale.ROOT)
                        + " donation for pickup.",
                "DONATION",
                donation.getDonationId(),
                eventKey);
    }

    public void pickupScheduled(String donationId) {
        Donation donation = requireDonation(donationId);
        notifyPickupParticipants(
                donation,
                NotificationType.PICKUP_SCHEDULED,
                "Pickup scheduled",
                "A pickup has been scheduled for your donation.",
                "pickup-scheduled");
    }

    public void pickupStarted(String donationId) {
        Donation donation = requireDonation(donationId);
        notifyPickupParticipants(
                donation,
                NotificationType.PICKUP_STARTED,
                "Pickup started",
                "The volunteer has started the scheduled pickup.",
                "pickup-started");
    }

    public void pickupCompleted(String donationId) {
        Donation donation = requireDonation(donationId);
        notifyPickupParticipants(
                donation,
                NotificationType.PICKUP_COMPLETED,
                "Pickup completed",
                "The scheduled pickup for your donation is complete.",
                "pickup-completed");
    }

    public void pickupCancelled(Donation donation) {
        notifyPickupParticipants(
                donation,
                NotificationType.PICKUP_CANCELLED,
                "Pickup cancelled",
                "The scheduled pickup for your donation was cancelled.",
                "pickup-cancelled");
    }

    public void beneficiaryRequestSubmitted(BeneficiaryRequest request) {
        String eventKey = "request-submitted:" + request.getRequestId();
        notifyUser(
                request.getBeneficiaryId(),
                NotificationType.BENEFICIARY_REQUEST_SUBMITTED,
                "Request submitted",
                "Your " + request.getItemType().toLowerCase(Locale.ROOT)
                        + " request was submitted for review.",
                "BENEFICIARY_REQUEST",
                request.getRequestId(),
                eventKey);
        notifyAdmins(
                NotificationType.BENEFICIARY_REQUEST_SUBMITTED,
                "Request needs review",
                "A beneficiary request is waiting for admin review.",
                "BENEFICIARY_REQUEST",
                request.getRequestId(),
                eventKey);
    }

    public void beneficiaryRequestApproved(BeneficiaryRequest request) {
        notifyUser(
                request.getBeneficiaryId(),
                NotificationType.BENEFICIARY_REQUEST_APPROVED,
                "Request approved",
                "Your beneficiary request has been approved.",
                "BENEFICIARY_REQUEST",
                request.getRequestId(),
                "request-approved:" + request.getRequestId());
    }

    public void beneficiaryRequestRejected(BeneficiaryRequest request) {
        notifyUser(
                request.getBeneficiaryId(),
                NotificationType.BENEFICIARY_REQUEST_REJECTED,
                "Request update",
                "Your beneficiary request was not approved.",
                "BENEFICIARY_REQUEST",
                request.getRequestId(),
                "request-rejected:" + request.getRequestId());
    }

    public void donationMatched(BeneficiaryRequest request) {
        String donationId = request.getMatchedDonationId();
        if (donationId == null) {
            return;
        }
        Donation donation = requireDonation(donationId);
        String eventKey = "donation-matched:" + request.getRequestId() + ":" + donationId;
        notifyUser(
                request.getBeneficiaryId(),
                NotificationType.DONATION_MATCHED,
                "Donation matched",
                "A donation has been matched to your request.",
                "BENEFICIARY_REQUEST",
                request.getRequestId(),
                eventKey);
        notifyUser(
                donation.getDonorId(),
                NotificationType.DONATION_MATCHED,
                "Donation matched",
                "Your donation has been matched to a beneficiary request.",
                "DONATION",
                donationId,
                eventKey);
    }

    public void donationDistributed(Donation donation) {
        String eventKey = "donation-distributed:" + donation.getDonationId();
        notifyUser(
                donation.getDonorId(),
                NotificationType.DONATION_DISTRIBUTED,
                "Donation distributed",
                "Your donation has been marked as distributed.",
                "DONATION",
                donation.getDonationId(),
                eventKey);
        if (donation.getMatchedRequestId() != null) {
            requestRepository.findById(donation.getMatchedRequestId()).ifPresent(request ->
                    notifyUser(
                            request.getBeneficiaryId(),
                            NotificationType.DONATION_DISTRIBUTED,
                            "Matched donation distributed",
                            "The donation matched to your request has been distributed.",
                            "BENEFICIARY_REQUEST",
                            request.getRequestId(),
                            eventKey));
        }
    }

    public void beneficiaryRequestFulfilled(BeneficiaryRequest request) {
        notifyUser(
                request.getBeneficiaryId(),
                NotificationType.BENEFICIARY_REQUEST_FULFILLED,
                "Request fulfilled",
                "Your beneficiary request has been fulfilled.",
                "BENEFICIARY_REQUEST",
                request.getRequestId(),
                "request-fulfilled:" + request.getRequestId());
    }

    private void notifyPickupParticipants(
            Donation donation,
            NotificationType type,
            String title,
            String message,
            String eventPrefix) {
        Instant scheduledAt = donation.getPickupScheduledAt();
        if (scheduledAt == null
                || donation.getPickupScheduleStatus() == null
                || (type == NotificationType.PICKUP_CANCELLED
                && donation.getPickupScheduleStatus() != PickupScheduleStatus.CANCELLED)) {
            return;
        }
        String eventKey = eventPrefix + ":" + donation.getDonationId() + ":" + scheduledAt;
        notifyUser(
                donation.getDonorId(),
                type,
                title,
                message,
                "DONATION",
                donation.getDonationId(),
                eventKey);
        notifyUser(
                donation.getVolunteerId(),
                type,
                title,
                message,
                "DONATION",
                donation.getDonationId(),
                eventKey);
    }

    private void notifyAdmins(
            NotificationType type,
            String title,
            String message,
            String referenceType,
            String referenceId,
            String eventKey) {
        for (String adminId : userRepository.findEnabledUserIdsByRole(UserRole.ADMIN)) {
            notifyUser(
                    adminId,
                    type,
                    title,
                    message,
                    referenceType,
                    referenceId,
                    eventKey);
        }
    }

    private void notifyUser(
            String recipientId,
            NotificationType type,
            String title,
            String message,
            String referenceType,
            String referenceId,
            String eventKey) {
        if (recipientId == null || recipientId.isBlank()) {
            return;
        }
        Notification notification = new Notification();
        notification.setNotificationId(UUID.nameUUIDFromBytes(
                (recipientId + ":" + eventKey).getBytes(StandardCharsets.UTF_8)).toString());
        notification.setRecipientId(recipientId);
        notification.setType(type);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setReferenceType(referenceType);
        notification.setReferenceId(referenceId);
        notification.setCreatedAt(Instant.now());
        notificationRepository.createIfAbsent(notification);
    }

    private Donation requireDonation(String donationId) {
        return donationRepository.findById(donationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donation not found"));
    }
}
