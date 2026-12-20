package com.warmconnect.controller;

import com.warmconnect.dto.MarkAllNotificationsReadResponse;
import com.warmconnect.dto.NotificationResponse;
import com.warmconnect.dto.UnreadCountResponse;
import com.warmconnect.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<List<NotificationResponse>> listOwn(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(notificationService.listOwnNotifications(jwt.getSubject()));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountResponse> unreadCount(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(new UnreadCountResponse(
                notificationService.getUnreadCount(jwt.getSubject())));
    }

    @PatchMapping("/{notificationId}/read")
    public ResponseEntity<NotificationResponse> markRead(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String notificationId) {
        return ResponseEntity.ok(
                notificationService.markRead(jwt.getSubject(), notificationId));
    }

    @PutMapping("/read-all")
    public ResponseEntity<MarkAllNotificationsReadResponse> markAllRead(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(new MarkAllNotificationsReadResponse(
                notificationService.markAllRead(jwt.getSubject())));
    }
}
