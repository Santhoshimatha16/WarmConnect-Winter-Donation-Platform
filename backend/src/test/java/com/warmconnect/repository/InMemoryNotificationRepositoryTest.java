package com.warmconnect.repository;

import com.warmconnect.model.Notification;
import com.warmconnect.model.NotificationType;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryNotificationRepositoryTest {

    @Test
    void notificationKeysAreRecipientScopedAndReadUpdatesAreIdempotent() {
        InMemoryNotificationRepository repository = new InMemoryNotificationRepository();
        Notification donorNotification = notification("shared-id", "donor-1");
        Notification volunteerNotification = notification("shared-id", "volunteer-1");

        assertTrue(repository.createIfAbsent(donorNotification));
        assertFalse(repository.createIfAbsent(notification("shared-id", "donor-1")));
        assertTrue(repository.createIfAbsent(volunteerNotification));
        assertEquals(1, repository.findByRecipientId("donor-1").size());
        assertEquals(1, repository.findByRecipientId("volunteer-1").size());
        assertEquals(1, repository.countUnread("donor-1"));

        Instant readAt = Instant.parse("2026-01-01T12:00:00Z");
        Notification marked = repository.markRead("donor-1", "shared-id", readAt)
                .orElseThrow();
        assertEquals(readAt, marked.getReadAt());
        assertTrue(repository.markRead("donor-1", "shared-id", readAt.plusSeconds(60)).isEmpty());
        assertEquals(readAt, repository.findByRecipientIdAndNotificationId("donor-1", "shared-id")
                .orElseThrow().getReadAt());
        assertTrue(repository.markRead("other-user", "shared-id", readAt).isEmpty());
        assertEquals(0, repository.countUnread("donor-1"));
        assertNull(repository.findByRecipientId("volunteer-1").get(0).getReadAt());
    }

    private static Notification notification(String notificationId, String recipientId) {
        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setRecipientId(recipientId);
        notification.setType(NotificationType.DONATION_CREATED);
        notification.setTitle("Donation created");
        notification.setMessage("Your donation was created.");
        notification.setCreatedAt(Instant.parse("2026-01-01T11:00:00Z"));
        return notification;
    }
}
