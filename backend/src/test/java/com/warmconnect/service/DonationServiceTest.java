package com.warmconnect.service;

import com.warmconnect.dto.DonationRequest;
import com.warmconnect.dto.DonationStatusRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DonationServiceTest {

    private DonationRepository repository;
    private UserRepository userRepository;
    private DonationService service;

    @BeforeEach
    void setUp() {
        repository = mock(DonationRepository.class);
        userRepository = mock(UserRepository.class);
        service = new DonationService(repository, userRepository);
    }

    @Test
    void registrationUsesAuthenticatedUserProfileAndIgnoresClientIdentity() {
        User donor = donor("donor-1");
        when(userRepository.findById("donor-1")).thenReturn(Optional.of(donor));
        when(repository.save(org.mockito.ArgumentMatchers.any(Donation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        DonationRequest request = new DonationRequest("jacket", 4, "  Pickup  ");

        Donation result = service.registerDonation("donor-1", request);

        assertEquals("donor-1", result.getDonorId());
        assertEquals("Profile Donor", result.getDonorName());
        assertEquals("JACKET", result.getItemType());
        assertEquals("Pickup", result.getPickupLocation());
    }

    @Test
    void registrationRejectsMissingOrNonDonorProfile() {
        when(userRepository.findById("donor-1")).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.registerDonation(
                        "donor-1", new DonationRequest("BLANKET", 1, "Pickup")));

        assertEquals(HttpStatus.FORBIDDEN.value(), exception.getStatusCode().value());
    }

    @Test
    void updateDonationNormalizesEditableFieldsAndRequiresOwnerAndAvailableDonation() {
        Donation updated = donation("donation-1", "AVAILABLE", "volunteer-1");
        updated.setDonorId("donor-1");
        updated.setMatchedRequestId(null);
        DonationRequest request = new DonationRequest("jacket", 4, "  Pickup  ");
        when(repository.findById("donation-1")).thenReturn(Optional.of(updated));
        when(repository.updateDetails(
                "donation-1", "donor-1", "JACKET", 4, "Pickup"))
                .thenReturn(Optional.of(updated));

        Optional<Donation> result = service.updateDonation(
                "donation-1", "donor-1", false, request);

        assertEquals(updated, result.orElseThrow());
        verify(repository).updateDetails(
                "donation-1", "donor-1", "JACKET", 4, "Pickup");
    }

    @Test
    void updateDonationHidesOtherOwnersAndDoesNotWrite() {
        Donation otherDonor = donation("donation-1", "AVAILABLE", null);
        otherDonor.setDonorId("another-donor");
        when(repository.findById("donation-1")).thenReturn(Optional.of(otherDonor));

        Optional<Donation> result = service.updateDonation(
                "donation-1",
                "donor-1",
                false,
                new DonationRequest("BLANKET", 1, "Pickup"));

        assertTrue(result.isEmpty());
        verify(repository, never()).updateDetails(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void updateDonationRejectsEveryNonAvailableOrMatchedDonation() {
        Donation assigned = donation("donation-1", "ASSIGNED", "volunteer-1");
        assigned.setDonorId("donor-1");
        when(repository.findById("donation-1")).thenReturn(Optional.of(assigned));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateDonation(
                        "donation-1", "donor-1", false,
                        new DonationRequest("BLANKET", 1, "Pickup")));

        assertEquals(HttpStatus.CONFLICT.value(), exception.getStatusCode().value());
        verify(repository, never()).updateDetails(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void donorCancellationUsesOwnedConditionalRepositoryOperation() {
        Donation donation = donation("donation-1", "AVAILABLE", null);
        donation.setDonorId("donor-1");
        Donation cancelled = donation("donation-1", "CANCELLED", null);
        cancelled.setDonorId("donor-1");
        when(repository.findById("donation-1")).thenReturn(Optional.of(donation));
        when(repository.cancelAvailableDonation("donation-1", "donor-1"))
                .thenReturn(Optional.of(cancelled));

        Optional<Donation> result = service.cancelDonation("donation-1", "donor-1");

        assertEquals("CANCELLED", result.orElseThrow().getStatus());
    }

    @Test
    void donorCancellationCannotCancelAnotherOwnersDonation() {
        Donation donation = donation("donation-1", "AVAILABLE", null);
        donation.setDonorId("another-donor");
        when(repository.findById("donation-1")).thenReturn(Optional.of(donation));

        assertTrue(service.cancelDonation("donation-1", "donor-1").isEmpty());
        verify(repository, never()).cancelAvailableDonation(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void assignmentRequiresVolunteerAndUsesConditionalExpectedStatus() {
        Donation current = donation("donation-1", "AVAILABLE", null);
        Donation assigned = donation("donation-1", "ASSIGNED", "volunteer-2");
        when(repository.findById("donation-1")).thenReturn(Optional.of(current));
        when(repository.updateStatus(
                "donation-1",
                DonationStatus.AVAILABLE,
                DonationStatus.ASSIGNED,
                "volunteer-2",
                false))
                .thenReturn(Optional.of(assigned));

        Optional<Donation> result = service.updateDonationStatus(
                "donation-1",
                new DonationStatusRequest(DonationStatus.ASSIGNED, "volunteer-2"));

        assertEquals(assigned, result.orElseThrow());
    }

    @Test
    void releasingAssignmentClearsVolunteerId() {
        Donation current = donation("donation-1", "ASSIGNED", "volunteer-2");
        Donation available = donation("donation-1", "AVAILABLE", null);
        when(repository.findById("donation-1")).thenReturn(Optional.of(current));
        when(repository.updateStatus(
                "donation-1",
                DonationStatus.ASSIGNED,
                DonationStatus.AVAILABLE,
                null,
                true))
                .thenReturn(Optional.of(available));

        Optional<Donation> result = service.updateDonationStatus(
                "donation-1",
                new DonationStatusRequest(DonationStatus.AVAILABLE, null));

        assertEquals(available, result.orElseThrow());
    }

    @Test
    void otherStatusTransitionsPreserveVolunteerAssignment() {
        Donation current = donation("donation-1", "ASSIGNED", "volunteer-2");
        Donation pickedUp = donation("donation-1", "PICKED_UP", "volunteer-2");
        when(repository.findById("donation-1")).thenReturn(Optional.of(current));
        when(repository.updateStatus(
                "donation-1",
                DonationStatus.ASSIGNED,
                DonationStatus.PICKED_UP,
                null,
                false))
                .thenReturn(Optional.of(pickedUp));

        Optional<Donation> result = service.updateDonationStatus(
                "donation-1",
                new DonationStatusRequest(DonationStatus.PICKED_UP, null));

        assertEquals("volunteer-2", result.orElseThrow().getVolunteerId());
    }

    @Test
    void invalidTransitionReturnsConflictWithoutUpdating() {
        when(repository.findById("donation-1"))
                .thenReturn(Optional.of(donation("donation-1", "AVAILABLE", null)));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateDonationStatus(
                        "donation-1",
                        new DonationStatusRequest(DonationStatus.PICKED_UP, null)));

        assertEquals(HttpStatus.CONFLICT.value(), exception.getStatusCode().value());
        verify(repository, never()).updateStatus(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void assignmentWithoutVolunteerReturnsBadRequest() {
        when(repository.findById("donation-1"))
                .thenReturn(Optional.of(donation("donation-1", "AVAILABLE", null)));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateDonationStatus(
                        "donation-1",
                        new DonationStatusRequest(DonationStatus.ASSIGNED, " ")));

        assertEquals(HttpStatus.BAD_REQUEST.value(), exception.getStatusCode().value());
    }

    @Test
    void missingDonationReturnsEmptyForStatusUpdate() {
        when(repository.findById("missing")).thenReturn(Optional.empty());

        Optional<Donation> result = service.updateDonationStatus(
                "missing",
                new DonationStatusRequest(DonationStatus.CANCELLED, null));

        assertFalse(result.isPresent());
    }

    @Test
    void concurrentStatusChangeReturnsConflict() {
        when(repository.findById("donation-1"))
                .thenReturn(Optional.of(donation("donation-1", "AVAILABLE", null)))
                .thenReturn(Optional.of(donation("donation-1", "ASSIGNED", "volunteer-2")));
        when(repository.updateStatus(
                "donation-1",
                DonationStatus.AVAILABLE,
                DonationStatus.CANCELLED,
                null,
                false))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateDonationStatus(
                        "donation-1",
                        new DonationStatusRequest(DonationStatus.CANCELLED, null)));

        assertEquals(HttpStatus.CONFLICT.value(), exception.getStatusCode().value());
    }

    @Test
    void concurrentDeletionReturnsNotFoundResult() {
        when(repository.findById("donation-1"))
                .thenReturn(Optional.of(donation("donation-1", "AVAILABLE", null)))
                .thenReturn(Optional.empty());
        when(repository.updateStatus(
                "donation-1",
                DonationStatus.AVAILABLE,
                DonationStatus.CANCELLED,
                null,
                false))
                .thenReturn(Optional.empty());

        Optional<Donation> result = service.updateDonationStatus(
                "donation-1",
                new DonationStatusRequest(DonationStatus.CANCELLED, null));

        assertTrue(result.isEmpty());
    }

    @Test
    void invalidStoredStatusReturnsConflict() {
        Donation invalid = donation("donation-1", "UNKNOWN", null);
        when(repository.findById("donation-1")).thenReturn(Optional.of(invalid));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateDonationStatus(
                        "donation-1",
                        new DonationStatusRequest(DonationStatus.CANCELLED, null)));

        assertEquals(HttpStatus.CONFLICT.value(), exception.getStatusCode().value());
    }

    private static Donation donation(String id, String status, String volunteerId) {
        Donation donation = new Donation();
        donation.setDonationId(id);
        donation.setDonorName("Donor");
        donation.setItemType("BLANKET");
        donation.setQuantity(2);
        donation.setPickupLocation("Pickup");
        donation.setVolunteerId(volunteerId);
        donation.setStatus(status);
        donation.setCreatedAt(Instant.parse("2026-12-19T10:00:00Z"));
        return donation;
    }

    private static User donor(String id) {
        User user = new User();
        user.setUserId(id);
        user.setFullName("Profile Donor");
        user.setRole(UserRole.DONOR);
        user.setEnabled(true);
        return user;
    }
}
