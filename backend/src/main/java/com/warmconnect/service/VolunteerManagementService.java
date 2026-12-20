package com.warmconnect.service;

import com.warmconnect.dto.DonationStatusRequest;
import com.warmconnect.dto.VolunteerProfileRequest;
import com.warmconnect.dto.VolunteerProfileResponse;
import com.warmconnect.dto.VolunteerProvisionRequest;
import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.exception.VolunteerConflictException;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.PickupScheduleStatus;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.model.VolunteerProfile;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.UserRepository;
import com.warmconnect.repository.VolunteerRepository;
import com.warmconnect.util.LocationTextMatcher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class VolunteerManagementService {

    private final VolunteerRepository volunteerRepository;
    private final UserRepository userRepository;
    private final DonationRepository donationRepository;
    private final PasswordEncoder passwordEncoder;

    public VolunteerManagementService(
            VolunteerRepository volunteerRepository,
            UserRepository userRepository,
            DonationRepository donationRepository,
            PasswordEncoder passwordEncoder) {
        this.volunteerRepository = volunteerRepository;
        this.userRepository = userRepository;
        this.donationRepository = donationRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public VolunteerProfileResponse createOwnProfile(
            String authenticatedUserId,
            VolunteerProfileRequest request) {
        requireVolunteer(authenticatedUserId);
        VolunteerProfile profile = new VolunteerProfile();
        profile.setVolunteerId(authenticatedUserId);
        profile.setAvailable(request.available());
        profile.setServiceAreas(normalizeAreas(request.serviceAreas()));
        profile.setMaxActiveAssignments(request.maxActiveAssignments());
        profile.setActiveAssignments(initialActiveAssignments(
                authenticatedUserId, request.maxActiveAssignments()));
        return VolunteerProfileResponse.from(volunteerRepository.createProfile(profile));
    }

    public Optional<VolunteerProfileResponse> getOwnProfile(String authenticatedUserId) {
        requireVolunteer(authenticatedUserId);
        return volunteerRepository.findProfile(authenticatedUserId)
                .map(VolunteerProfileResponse::from);
    }

    public Optional<VolunteerProfileResponse> updateOwnProfile(
            String authenticatedUserId,
            VolunteerProfileRequest request) {
        requireVolunteer(authenticatedUserId);
        return updateProfile(authenticatedUserId, request);
    }

    public List<VolunteerProfileResponse> listVolunteers() {
        return volunteerRepository.findAllProfiles().stream()
                .map(VolunteerProfileResponse::from)
                .toList();
    }

    public List<VolunteerProfileResponse> listEligibleVolunteers(String pickupLocation) {
        if (pickupLocation == null
                || pickupLocation.length() > 500
                || LocationTextMatcher.normalize(pickupLocation).isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A valid pickup location is required");
        }
        return volunteerRepository.findEligibleProfiles(pickupLocation).stream()
                .map(VolunteerProfileResponse::from)
                .toList();
    }

    public Optional<VolunteerProfileResponse> updateVolunteerProfile(
            String volunteerId,
            VolunteerProfileRequest request) {
        requireVolunteer(volunteerId);
        return updateProfile(volunteerId, request);
    }

    public VolunteerProfileResponse provisionVolunteer(VolunteerProvisionRequest request) {
        String email = normalizeEmail(request.email());
        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            user = createVolunteerUser(request, email);
        } else if (user.getRole() != UserRole.VOLUNTEER || !user.isEnabled()) {
            throw conflict("An enabled volunteer account cannot be created for this email");
        }

        Optional<VolunteerProfile> existing =
                volunteerRepository.findProfile(user.getUserId());
        if (existing.isPresent()) {
            return VolunteerProfileResponse.from(existing.get());
        }

        VolunteerProfile profile = new VolunteerProfile();
        profile.setVolunteerId(user.getUserId());
        profile.setAvailable(true);
        profile.setServiceAreas(normalizeAreas(request.serviceAreas()));
        profile.setMaxActiveAssignments(request.maxActiveAssignments());
        profile.setActiveAssignments(initialActiveAssignments(
                user.getUserId(), request.maxActiveAssignments()));
        try {
            return VolunteerProfileResponse.from(volunteerRepository.createProfile(profile));
        } catch (VolunteerConflictException exception) {
            return volunteerRepository.findProfile(user.getUserId())
                    .map(VolunteerProfileResponse::from)
                    .orElseThrow(() -> exception);
        }
    }

    public Optional<Donation> assignDonation(String donationId, String volunteerId) {
        Donation donation = donationRepository.findById(donationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donation not found"));
        DonationStatus currentStatus = parseStatus(donation.getStatus());
        if (!currentStatus.canTransitionTo(DonationStatus.ASSIGNED)
                || currentStatus != DonationStatus.AVAILABLE) {
            throw conflict("Only AVAILABLE donations can be assigned");
        }

        User volunteer = requireVolunteer(volunteerId);
        VolunteerProfile profile = volunteerRepository.findProfile(volunteer.getUserId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Volunteer profile not found"));
        if (!profile.isAvailable()) {
            throw conflict("Volunteer is unavailable for new assignments");
        }
        if (profile.getActiveAssignments() >= profile.getMaxActiveAssignments()) {
            throw conflict("Volunteer assignment capacity is full");
        }
        if (donation.getPickupLocation() == null
                || donation.getPickupLocation().isBlank()) {
            throw conflict("Donation pickup location is required for assignment");
        }
        if (!servesArea(profile, donation.getPickupLocation())) {
            throw conflict("Volunteer does not serve the donation pickup area");
        }

        Optional<Donation> assigned = volunteerRepository.assignDonation(
                donationId, volunteer.getUserId(), donation.getPickupLocation());
        if (assigned.isPresent()) {
            return assigned;
        }
        if (donationRepository.findById(donationId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Donation not found");
        }
        throw conflict("Donation assignment conflicted with another update");
    }

    public List<Donation> getOwnAssignedDonations(String authenticatedUserId) {
        requireVolunteer(authenticatedUserId);
        return volunteerRepository.findAssignedDonations(authenticatedUserId);
    }

    public Optional<Donation> markOwnDonationPickedUp(
            String authenticatedUserId,
            String donationId) {
        requireVolunteer(authenticatedUserId);
        Donation donation = donationRepository.findById(donationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donation not found"));
        if (!authenticatedUserId.equals(donation.getVolunteerId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Donation not found");
        }
        if (!DonationStatus.ASSIGNED.name().equals(donation.getStatus())) {
            throw conflict("Only assigned donations can be marked picked up");
        }
        if (donation.getPickupScheduleStatus() == PickupScheduleStatus.SCHEDULED) {
            throw conflict("Start the scheduled pickup before marking it picked up");
        }

        Optional<Donation> updated = volunteerRepository.transitionDonation(
                donationId,
                authenticatedUserId,
                DonationStatus.ASSIGNED,
                DonationStatus.PICKED_UP,
                false,
                donation.getPickupScheduledAt(),
                donation.getPickupScheduleStatus());
        if (updated.isPresent()) {
            return updated;
        }
        return resolveStatusConflict(donationId, authenticatedUserId);
    }

    public Optional<Donation> updateDonationStatusAsAdmin(
            String donationId,
            DonationStatusRequest request) {
        if (request == null || request.status() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Donation status is required");
        }
        Donation donation = donationRepository.findById(donationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Donation not found"));
        DonationStatus current = parseStatus(donation.getStatus());
        DonationStatus target = request.status();
        if (!current.canTransitionTo(target)) {
            throw conflict("Invalid donation status transition");
        }
        if (target == DonationStatus.CANCELLED
                && donation.getMatchedRequestId() != null) {
            throw conflict("A donation matched to a beneficiary request cannot be cancelled");
        }
        if (target == DonationStatus.ASSIGNED) {
            String volunteerId = request.volunteerId() == null
                    ? null
                    : request.volunteerId().trim();
            if (volunteerId == null || volunteerId.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "volunteerId is required for assignment");
            }
            return assignDonation(donationId, volunteerId);
        }

        if (donation.getVolunteerId() != null
                && (current == DonationStatus.ASSIGNED
                || current == DonationStatus.PICKED_UP)) {
            boolean clearVolunteerId = current == DonationStatus.ASSIGNED
                    && target == DonationStatus.AVAILABLE;
            Optional<Donation> updated = volunteerRepository.transitionDonation(
                    donationId,
                    donation.getVolunteerId(),
                    current,
                    target,
                    clearVolunteerId,
                    donation.getPickupScheduledAt(),
                    donation.getPickupScheduleStatus());
            if (updated.isPresent()) {
                return updated;
            }
            return resolveStatusConflict(donationId, donation.getVolunteerId());
        }

        Optional<Donation> updated = donationRepository.updateStatus(
                donationId,
                current,
                target,
                null,
                false);
        if (updated.isPresent() || donationRepository.findById(donationId).isEmpty()) {
            return updated;
        }
        throw conflict("Donation status changed while the update was in progress");
    }

    private User createVolunteerUser(VolunteerProvisionRequest request, String email) {
        User user = new User();
        user.setUserId(UUID.randomUUID().toString());
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setPhone(request.phone());
        user.setRole(UserRole.VOLUNTEER);
        user.setEnabled(true);
        user.setCreatedAt(Instant.now());
        try {
            return userRepository.save(user);
        } catch (DuplicateEmailException exception) {
            return userRepository.findByEmail(email)
                    .filter(existing -> existing.getRole() == UserRole.VOLUNTEER
                            && existing.isEnabled())
                    .orElseThrow(() -> conflict(
                            "An enabled volunteer account cannot be created for this email"));
        }
    }

    private Optional<VolunteerProfileResponse> updateProfile(
            String volunteerId,
            VolunteerProfileRequest request) {
        return volunteerRepository.updateProfile(
                        volunteerId,
                        request.available(),
                        normalizeAreas(request.serviceAreas()),
                        request.maxActiveAssignments())
                .map(VolunteerProfileResponse::from);
    }

    private int initialActiveAssignments(String volunteerId, int maxActiveAssignments) {
        int activeAssignments = volunteerRepository.countActiveAssignments(volunteerId);
        if (activeAssignments > maxActiveAssignments) {
            throw conflict(
                    "Maximum capacity cannot be less than existing active assignments");
        }
        return activeAssignments;
    }

    private User requireVolunteer(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN, "Volunteer account is not available"));
        if (!user.isEnabled() || user.getRole() != UserRole.VOLUNTEER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Volunteer account is not available");
        }
        return user;
    }

    private Optional<Donation> resolveStatusConflict(
            String donationId,
            String volunteerId) {
        Optional<Donation> current = donationRepository.findById(donationId);
        if (current.isEmpty()
                || !volunteerId.equals(current.get().getVolunteerId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Donation not found");
        }
        throw conflict("Donation status changed while the update was in progress");
    }

    private static DonationStatus parseStatus(String value) {
        try {
            return DonationStatus.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw conflict("Donation has an unsupported current status");
        }
    }

    private static boolean servesArea(VolunteerProfile profile, String pickupLocation) {
        return LocationTextMatcher.servesArea(profile.getServiceAreas(), pickupLocation);
    }

    private static List<String> normalizeAreas(List<String> areas) {
        if (areas == null || areas.isEmpty() || areas.size() > 50) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Enter between 1 and 50 service areas");
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String area : areas) {
            if (area == null || area.isBlank() || area.length() > 100) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Each service area must be 1 to 100 characters");
            }
            String normalizedArea = LocationTextMatcher.normalize(area);
            if (normalizedArea.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Each service area must include letters or numbers");
            }
            normalized.add(normalizedArea);
        }
        if (normalized.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "At least one service area is required");
        }
        return new ArrayList<>(normalized);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
