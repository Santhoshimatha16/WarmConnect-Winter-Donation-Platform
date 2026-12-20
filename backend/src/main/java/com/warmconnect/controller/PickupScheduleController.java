package com.warmconnect.controller;

import com.warmconnect.dto.PickupScheduleRequest;
import com.warmconnect.dto.PickupScheduleResponse;
import com.warmconnect.dto.PickupScheduleStatusRequest;
import com.warmconnect.service.PickupScheduleService;
import com.warmconnect.service.NotificationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class PickupScheduleController {

    private final PickupScheduleService pickupScheduleService;
    private final NotificationService notificationService;

    public PickupScheduleController(
            PickupScheduleService pickupScheduleService,
            NotificationService notificationService) {
        this.pickupScheduleService = pickupScheduleService;
        this.notificationService = notificationService;
    }

    @PostMapping("/api/admin/donations/{donationId}/pickup-schedule")
    public ResponseEntity<PickupScheduleResponse> schedulePickup(
            @PathVariable String donationId,
            @Valid @RequestBody PickupScheduleRequest request) {
        PickupScheduleResponse schedule = pickupScheduleService.schedulePickup(
                donationId, request.scheduledAt().toInstant());
        notificationService.pickupScheduled(donationId);
        return ResponseEntity.status(HttpStatus.CREATED).body(schedule);
    }

    @GetMapping("/api/volunteers/me/pickup-schedule")
    public ResponseEntity<List<PickupScheduleResponse>> getOwnPickupSchedule(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(
                pickupScheduleService.getOwnPickupSchedule(jwt.getSubject()));
    }

    @PatchMapping("/api/volunteers/me/pickup-schedule/{donationId}/status")
    public ResponseEntity<PickupScheduleResponse> updateOwnPickupProgress(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String donationId,
            @Valid @RequestBody PickupScheduleStatusRequest request) {
        PickupScheduleResponse schedule = pickupScheduleService.updateOwnPickupProgress(
                jwt.getSubject(), donationId, request.status());
        if (schedule.pickupScheduleStatus()
                == com.warmconnect.model.PickupScheduleStatus.IN_PROGRESS) {
            notificationService.pickupStarted(donationId);
        } else if (schedule.pickupScheduleStatus()
                == com.warmconnect.model.PickupScheduleStatus.COMPLETED) {
            notificationService.pickupCompleted(donationId);
        }
        return ResponseEntity.ok(schedule);
    }
}
