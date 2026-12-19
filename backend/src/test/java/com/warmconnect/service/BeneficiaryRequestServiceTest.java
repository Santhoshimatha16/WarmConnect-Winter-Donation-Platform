package com.warmconnect.service;

import com.warmconnect.dto.BeneficiaryRequestCreateRequest;
import com.warmconnect.exception.BeneficiaryRequestConflictException;
import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.Donation;
import com.warmconnect.model.RequestUrgency;
import com.warmconnect.repository.BeneficiaryRequestRepository;
import com.warmconnect.repository.DonationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BeneficiaryRequestServiceTest {

    private BeneficiaryRequestRepository requestRepository;
    private DonationRepository donationRepository;
    private BeneficiaryRequestService service;

    @BeforeEach
    void setUp() {
        requestRepository = mock(BeneficiaryRequestRepository.class);
        donationRepository = mock(DonationRepository.class);
        service = new BeneficiaryRequestService(requestRepository, donationRepository);
    }

    @Test
    void createUsesAuthenticatedBeneficiaryAndStartsPending() {
        when(requestRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        BeneficiaryRequest created = service.create(
                "jwt-beneficiary",
                new BeneficiaryRequestCreateRequest(
                        "blanket", 2, "  North  ", RequestUrgency.HIGH));

        assertEquals("jwt-beneficiary", created.getBeneficiaryId());
        assertEquals("BLANKET", created.getItemType());
        assertEquals("North", created.getDeliveryLocation());
        assertEquals(BeneficiaryRequestStatus.PENDING, created.getStatus());
        assertTrue(created.getCreatedAt() != null);
    }

    @Test
    void beneficiaryCannotReadAnotherBeneficiaryRequest() {
        BeneficiaryRequest request = request("owner-1", BeneficiaryRequestStatus.PENDING);
        when(requestRepository.findById("request-1")).thenReturn(Optional.of(request));

        assertTrue(service.getOwnRequest("request-1", "owner-2").isEmpty());
    }

    @Test
    void duplicateReviewIsRejectedAsConflict() {
        BeneficiaryRequest request = request("beneficiary-1", BeneficiaryRequestStatus.APPROVED);
        when(requestRepository.findById("request-1")).thenReturn(Optional.of(request));

        assertThrows(BeneficiaryRequestConflictException.class,
                () -> service.approve("request-1", "admin-1"));
    }

    @Test
    void beneficiaryCanCancelOwnUnmatchedApprovedRequest() {
        BeneficiaryRequest request = request(
                "beneficiary-1", BeneficiaryRequestStatus.APPROVED);
        when(requestRepository.findById("request-1")).thenReturn(Optional.of(request));
        when(requestRepository.cancel(eq("request-1"), eq("beneficiary-1"), any()))
                .thenReturn(Optional.of(request));

        assertTrue(service.cancelOwnRequest("request-1", "beneficiary-1").isPresent());
    }

    @Test
    void matchedRequestCannotBeCancelled() {
        BeneficiaryRequest request = request(
                "beneficiary-1", BeneficiaryRequestStatus.APPROVED);
        request.setMatchedDonationId("donation-1");
        when(requestRepository.findById("request-1")).thenReturn(Optional.of(request));

        assertThrows(BeneficiaryRequestConflictException.class,
                () -> service.cancelOwnRequest("request-1", "beneficiary-1"));
    }

    @Test
    void matchingRequiresCompatibleAvailableDonationAndUsesRequestQuantity() {
        BeneficiaryRequest request = request(
                "beneficiary-1", BeneficiaryRequestStatus.APPROVED);
        Donation donation = donation("donation-1", "AVAILABLE", "BLANKET", 3);
        when(requestRepository.findById("request-1")).thenReturn(Optional.of(request));
        when(donationRepository.findById("donation-1")).thenReturn(Optional.of(donation));
        when(requestRepository.matchDonation(
                eq("request-1"), eq("donation-1"), eq("BLANKET"), eq(2), any()))
                .thenReturn(Optional.of(request));

        assertTrue(service.matchDonation("request-1", "donation-1").isPresent());
        verify(requestRepository).matchDonation(
                eq("request-1"), eq("donation-1"), eq("BLANKET"), eq(2), any());
    }

    @Test
    void matchingRejectsInsufficientDonationQuantity() {
        BeneficiaryRequest request = request(
                "beneficiary-1", BeneficiaryRequestStatus.APPROVED);
        when(requestRepository.findById("request-1")).thenReturn(Optional.of(request));
        when(donationRepository.findById("donation-1"))
                .thenReturn(Optional.of(donation("donation-1", "AVAILABLE", "BLANKET", 1)));

        assertThrows(BeneficiaryRequestConflictException.class,
                () -> service.matchDonation("request-1", "donation-1"));
    }

    @Test
    void fulfillmentRequiresDonationToBeDistributed() {
        BeneficiaryRequest request = request(
                "beneficiary-1", BeneficiaryRequestStatus.APPROVED);
        request.setMatchedDonationId("donation-1");
        when(requestRepository.findById("request-1")).thenReturn(Optional.of(request));
        when(donationRepository.findById("donation-1"))
                .thenReturn(Optional.of(donation("donation-1", "PICKED_UP", "BLANKET", 2)));

        assertThrows(BeneficiaryRequestConflictException.class,
                () -> service.fulfill("request-1", "admin-1"));
    }

    private static BeneficiaryRequest request(
            String beneficiaryId,
            BeneficiaryRequestStatus status) {
        BeneficiaryRequest request = new BeneficiaryRequest();
        request.setRequestId("request-1");
        request.setBeneficiaryId(beneficiaryId);
        request.setItemType("BLANKET");
        request.setQuantity(2);
        request.setDeliveryLocation("North");
        request.setUrgency(RequestUrgency.HIGH);
        request.setStatus(status);
        request.setCreatedAt(Instant.now());
        request.setUpdatedAt(Instant.now());
        return request;
    }

    private static Donation donation(String id, String status, String itemType, int quantity) {
        Donation donation = new Donation();
        donation.setDonationId(id);
        donation.setItemType(itemType);
        donation.setQuantity(quantity);
        donation.setStatus(status);
        return donation;
    }
}
