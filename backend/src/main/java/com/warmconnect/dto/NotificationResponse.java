package com.warmconnect.dto;

import com.warmconnect.model.Notification;
import com.warmconnect.model.NotificationType;

import java.time.Instant;

public record NotificationResponse(
        String notificationId,
        NotificationType type,
        String title,
        String message,
        String referenceType,
        String referenceId,
        Instant createdAt,
        Instant readAt,
        boolean read) {

    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getNotificationId(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getReferenceType(),
                notification.getReferenceId(),
                notification.getCreatedAt(),
                notification.getReadAt(),
                notification.getReadAt() != null);
    }
}
