package com.warmconnect.service;

import com.warmconnect.dto.PickupScheduleResponse;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.VolunteerRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

@Service
public class PickupScheduleService {

    private final DonationRepository donationRepository;
    private final VolunteerRepository volunteerRepository;
    private final VolunteerManagementService volunteerManagementService;

    public PickupScheduleService(
            DonationRepository donationRepository,
            VolunteerRepository volunteerRepository,
            VolunteerManagementService volunteerManagementService) {
        this.donationRepository = donationRepository;
        this.volunteerRepository = volunteerRepository;
        this.volunteerManagementService = volunteerManagementService;
    }

    public PickupScheduleResponse schedulePickup(
            String donationId,
            Instant scheduledAt) {
        if (scheduledAt == null
                || scheduledAt.getEpochSecond() % 60 != 0
                || scheduledAt.getNano() != 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Pickup time must be on a whole minute");
        }
        if (!scheduledAt.isAfter(Instant.now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Pickup time must be in the future");
        }

        Donation donation = donationRepository.findById(donationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donation not found"));
        if (!DonationStatus.ASSIGNED.name().equals(donation.getStatus())
                || donation.getVolunteerId() == null
                || donation.getVolunteerId().isBlank()) {
            throw conflict("Only assigned donations can be scheduled");
        }
        if (donation.getPickupLocation() == null
                || donation.getPickupLocation().isBlank()) {
            throw conflict("Assigned donation has no pickup location");
        }
        if (donation.getPickupScheduledAt() != null
                && donation.getPickupScheduleStatus() != PickupScheduleStatus.CANCELLED) {
            throw conflict("Donation already has an active pickup schedule");
        }

        return volunteerRepository.schedulePickup(
                        donationId,
                        donation.getVolunteerId(),
                        scheduledAt,
                        donation.getPickupLocation())
                .map(PickupScheduleResponse::from)
                .orElseThrow(() -> conflict(
                        "Pickup schedule conflicts with the donation or volunteer schedule"));
    }

    public List<PickupScheduleResponse> getOwnPickupSchedule(String volunteerId) {
        return volunteerManagementService.getOwnAssignedDonations(volunteerId).stream()
                .filter(donation -> donation.getPickupScheduledAt() != null)
                .filter(donation -> donation.getPickupScheduleStatus()
                        != PickupScheduleStatus.CANCELLED)
                .sorted(Comparator.comparing(Donation::getPickupScheduledAt))
                .map(PickupScheduleResponse::from)
                .toList();
    }

    public PickupScheduleResponse updateOwnPickupProgress(
            String volunteerId,
            String donationId,
            PickupScheduleStatus targetStatus) {
        volunteerManagementService.getOwnAssignedDonations(volunteerId);
        Donation donation = donationRepository.findById(donationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donation not found"));
        if (!volunteerId.equals(donation.getVolunteerId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Donation not found");
        }
        if (donation.getPickupScheduledAt() == null
                || donation.getPickupScheduleStatus() == null) {
            throw conflict("Donation has no active pickup schedule");
        }

        PickupScheduleStatus currentStatus = donation.getPickupScheduleStatus();
        boolean validTransition =
                currentStatus == PickupScheduleStatus.SCHEDULED
                        && targetStatus == PickupScheduleStatus.IN_PROGRESS
                || currentStatus == PickupScheduleStatus.IN_PROGRESS
                        && targetStatus == PickupScheduleStatus.COMPLETED;
        if (!validTransition) {
            throw conflict("Invalid pickup schedule status transition");
        }
        if (!DonationStatus.ASSIGNED.name().equals(donation.getStatus())) {
            throw conflict("Only assigned donations can progress through a pickup schedule");
        }

        return volunteerRepository.transitionPickupSchedule(
                        donationId,
                        volunteerId,
                        donation.getPickupScheduledAt(),
                        currentStatus,
                        targetStatus)
                .map(PickupScheduleResponse::from)
                .orElseThrow(() -> conflict(
                        "Pickup schedule changed while the update was in progress"));
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
