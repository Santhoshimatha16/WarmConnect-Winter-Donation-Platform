package com.warmconnect.service;

import com.warmconnect.dto.VolunteerProfileRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.model.VolunteerProfile;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.UserRepository;
import com.warmconnect.repository.VolunteerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VolunteerManagementServiceTest {

    private VolunteerRepository volunteerRepository;
    private UserRepository userRepository;
    private DonationRepository donationRepository;
    private VolunteerManagementService service;

    @BeforeEach
    void setUp() {
        volunteerRepository = mock(VolunteerRepository.class);
        userRepository = mock(UserRepository.class);
        donationRepository = mock(DonationRepository.class);
        service = new VolunteerManagementService(
                volunteerRepository,
                userRepository,
                donationRepository,
                mock(PasswordEncoder.class));
    }

    @Test
    void createsAndUpdatesAuthenticatedVolunteersOwnProfile() {
        when(userRepository.findById("volunteer-1"))
                .thenReturn(Optional.of(volunteerUser("volunteer-1")));
        when(volunteerRepository.countActiveAssignments("volunteer-1")).thenReturn(0);
        when(volunteerRepository.createProfile(any(VolunteerProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(volunteerRepository.updateProfile(
                "volunteer-1", false, List.of("north"), 3))
                .thenAnswer(invocation -> Optional.of(profile(
                        "volunteer-1", false, List.of("north"), 3, 0)));

        var created = service.createOwnProfile(
                "volunteer-1",
                new VolunteerProfileRequest(true, List.of(" North "), 2));
        var updated = service.updateOwnProfile(
                "volunteer-1",
                new VolunteerProfileRequest(false, List.of("north"), 3))
                .orElseThrow();

        assertEquals(List.of("north"), created.serviceAreas());
        assertEquals(2, created.maxActiveAssignments());
        assertEquals(false, updated.available());
        assertEquals(3, updated.maxActiveAssignments());
    }

    @Test
    void profileCreationCountsExistingAssignmentsBeforeAcceptingCapacity() {
        when(userRepository.findById("volunteer-1"))
                .thenReturn(Optional.of(volunteerUser("volunteer-1")));
        when(volunteerRepository.countActiveAssignments("volunteer-1")).thenReturn(2);

        assertThrows(ResponseStatusException.class, () -> service.createOwnProfile(
                "volunteer-1",
                new VolunteerProfileRequest(true, List.of("North"), 1)));

        verify(volunteerRepository, never()).createProfile(any(VolunteerProfile.class));
    }

    @Test
    void profileCreationRejectsServiceAreasWithoutLocationText() {
        when(userRepository.findById("volunteer-1"))
                .thenReturn(Optional.of(volunteerUser("volunteer-1")));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createOwnProfile(
                        "volunteer-1",
                        new VolunteerProfileRequest(true, List.of("!!!"), 2)));

        assertEquals(400, exception.getStatusCode().value());
        verify(volunteerRepository, never()).createProfile(any(VolunteerProfile.class));
    }

    @Test
    void assignmentPersistsActualVolunteerUserId() {
        Donation available = donation("donation-1", "AVAILABLE", null, "North");
        Donation assigned = donation("donation-1", "ASSIGNED", "volunteer-1", "North");
        when(donationRepository.findById("donation-1")).thenReturn(Optional.of(available));
        when(userRepository.findById("volunteer-1"))
                .thenReturn(Optional.of(volunteerUser("volunteer-1")));
        when(volunteerRepository.findProfile("volunteer-1"))
                .thenReturn(Optional.of(profile(
                        "volunteer-1", true, List.of("north"), 2, 0)));
        when(volunteerRepository.assignDonation("donation-1", "volunteer-1", "North"))
                .thenReturn(Optional.of(assigned));

        Donation result = service.assignDonation("donation-1", "volunteer-1")
                .orElseThrow();

        assertEquals("volunteer-1", result.getVolunteerId());
        verify(volunteerRepository).assignDonation("donation-1", "volunteer-1", "North");
    }

    @Test
    void assignmentAcceptsNormalizedServiceAreaWithinPickupLocationText() {
        String pickupLocation = "42 Main Street, NORTH-SHORE";
        Donation available = donation("donation-1", "AVAILABLE", null, pickupLocation);
        Donation assigned = donation("donation-1", "ASSIGNED", "volunteer-1", pickupLocation);
        when(donationRepository.findById("donation-1")).thenReturn(Optional.of(available));
        when(userRepository.findById("volunteer-1"))
                .thenReturn(Optional.of(volunteerUser("volunteer-1")));
        when(volunteerRepository.findProfile("volunteer-1"))
                .thenReturn(Optional.of(profile(
                        "volunteer-1", true, List.of("North Shore"), 2, 0)));
        when(volunteerRepository.assignDonation(
                "donation-1", "volunteer-1", pickupLocation))
                .thenReturn(Optional.of(assigned));

        Donation result = service.assignDonation("donation-1", "volunteer-1")
                .orElseThrow();

        assertEquals("ASSIGNED", result.getStatus());
        verify(volunteerRepository).assignDonation(
                "donation-1", "volunteer-1", pickupLocation);
    }

    @Test
    void eligibleVolunteerDiscoveryRejectsNonLocationText() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.listEligibleVolunteers("..."));

        assertEquals(400, exception.getStatusCode().value());
        verify(volunteerRepository, never()).findEligibleProfiles(any());
    }

    @Test
    void assignmentRejectsUnavailableFullOrIneligibleVolunteers() {
        Donation available = donation("donation-1", "AVAILABLE", null, "North");
        when(donationRepository.findById("donation-1"))
                .thenReturn(Optional.of(available));
        when(userRepository.findById("volunteer-1"))
                .thenReturn(Optional.of(volunteerUser("volunteer-1")));

        when(volunteerRepository.findProfile("volunteer-1"))
                .thenReturn(Optional.of(profile(
                        "volunteer-1", false, List.of("north"), 2, 0)));
        assertThrows(ResponseStatusException.class,
                () -> service.assignDonation("donation-1", "volunteer-1"));

        when(volunteerRepository.findProfile("volunteer-1"))
                .thenReturn(Optional.of(profile(
                        "volunteer-1", true, List.of("north"), 1, 1)));
        assertThrows(ResponseStatusException.class,
                () -> service.assignDonation("donation-1", "volunteer-1"));

        when(volunteerRepository.findProfile("volunteer-1"))
                .thenReturn(Optional.of(profile(
                        "volunteer-1", true, List.of("south"), 2, 0)));
        assertThrows(ResponseStatusException.class,
                () -> service.assignDonation("donation-1", "volunteer-1"));

        verify(volunteerRepository, never())
                .assignDonation(any(), any(), any());
    }

    @Test
    void assignmentRejectsDonationsOutsideAvailableState() {
        when(donationRepository.findById("donation-1"))
                .thenReturn(Optional.of(donation(
                        "donation-1", "PICKED_UP", "volunteer-2", "North")));

        assertThrows(ResponseStatusException.class,
                () -> service.assignDonation("donation-1", "volunteer-1"));
        verify(volunteerRepository, never())
                .assignDonation(any(), any(), any());
    }

    @Test
    void volunteersCannotReadOrUpdateAnotherVolunteersDonation() {
        when(userRepository.findById("volunteer-1"))
                .thenReturn(Optional.of(volunteerUser("volunteer-1")));
        when(donationRepository.findById("donation-1"))
                .thenReturn(Optional.of(donation(
                        "donation-1", "ASSIGNED", "volunteer-2", "North")));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.markOwnDonationPickedUp("volunteer-1", "donation-1"));

        assertEquals(404, exception.getStatusCode().value());
        verify(volunteerRepository, never())
                .transitionDonation(
                        any(),
                        any(),
                        any(),
                        any(),
                        org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void volunteerPickupFollowsAssignedToPickedUpTransition() {
        Donation assigned = donation("donation-1", "ASSIGNED", "volunteer-1", "North");
        Donation pickedUp = donation("donation-1", "PICKED_UP", "volunteer-1", "North");
        when(userRepository.findById("volunteer-1"))
                .thenReturn(Optional.of(volunteerUser("volunteer-1")));
        when(donationRepository.findById("donation-1"))
                .thenReturn(Optional.of(assigned));
        when(volunteerRepository.transitionDonation(
                "donation-1",
                "volunteer-1",
                DonationStatus.ASSIGNED,
                DonationStatus.PICKED_UP,
                false,
                null,
                null))
                .thenReturn(Optional.of(pickedUp));

        Donation result = service.markOwnDonationPickedUp(
                "volunteer-1", "donation-1").orElseThrow();

        assertEquals("PICKED_UP", result.getStatus());
        assertTrue(DonationStatus.ASSIGNED.canTransitionTo(DonationStatus.PICKED_UP));
    }

    private static User volunteerUser(String id) {
        User user = new User();
        user.setUserId(id);
        user.setRole(UserRole.VOLUNTEER);
        user.setEnabled(true);
        return user;
    }

    private static VolunteerProfile profile(
            String id,
            boolean available,
            List<String> areas,
            int capacity,
            int active) {
        VolunteerProfile profile = new VolunteerProfile();
        profile.setVolunteerId(id);
        profile.setAvailable(available);
        profile.setServiceAreas(areas);
        profile.setMaxActiveAssignments(capacity);
        profile.setActiveAssignments(active);
        return profile;
    }

    private static Donation donation(
            String id,
            String status,
            String volunteerId,
            String pickupLocation) {
        Donation donation = new Donation();
        donation.setDonationId(id);
        donation.setDonorName("Donor");
        donation.setItemType("BLANKET");
        donation.setQuantity(1);
        donation.setPickupLocation(pickupLocation);
        donation.setVolunteerId(volunteerId);
        donation.setStatus(status);
        donation.setCreatedAt(Instant.parse("2026-12-19T10:00:00Z"));
        return donation;
    }
}
