package com.warmconnect.repository;

import com.warmconnect.model.Notification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository {

    boolean createIfAbsent(Notification notification);

    List<Notification> findByRecipientId(String recipientId);

    Optional<Notification> findByRecipientIdAndNotificationId(
            String recipientId,
            String notificationId);

    Optional<Notification> markRead(
            String recipientId,
            String notificationId,
            Instant readAt);

    int countUnread(String recipientId);
}
