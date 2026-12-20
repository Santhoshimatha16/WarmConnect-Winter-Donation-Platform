package com.warmconnect.controller;

import com.warmconnect.dto.DonationRequest;
import com.warmconnect.dto.DonationStatusRequest;
import com.warmconnect.model.Donation;
import com.warmconnect.service.DonationService;
import com.warmconnect.service.NotificationService;
import com.warmconnect.service.VolunteerManagementService;
import com.warmconnect.service.image.DonationImageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DonationControllerTest {

    private DonationService donationService;
    private VolunteerManagementService volunteerService;
    private DonationImageService donationImageService;
    private NotificationService notificationService;
    private LocalValidatorFactoryBean validator;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        donationService = mock(DonationService.class);
        volunteerService = mock(VolunteerManagementService.class);
        donationImageService = mock(DonationImageService.class);
        notificationService = mock(NotificationService.class);
        validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new DonationController(
                                donationService,
                                volunteerService,
                                donationImageService,
                                notificationService))
                .setValidator(validator)
                .build();
    }

    @AfterEach
    void tearDown() {
        validator.close();
    }

    @Test
    void getDonationReturnsDonation() throws Exception {
        when(donationService.getDonationByIdForUser("donation-1", "donor-1", false))
                .thenReturn(Optional.of(donation("donation-1", "AVAILABLE", null)));

        mockMvc.perform(get("/api/donations/{id}", "donation-1")
                        .principal(donorAuthentication()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.donationId").value("donation-1"))
                .andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    @Test
    void getDonationReturnsNotFound() throws Exception {
        when(donationService.getDonationByIdForUser("missing", "donor-1", false))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/donations/{id}", "missing")
                        .principal(donorAuthentication()))
                .andExpect(status().isNotFound());
    }

    @Test
    void putDonationUpdatesEditableFields() throws Exception {
        when(donationService.updateDonation(
                org.mockito.ArgumentMatchers.eq("donation-1"),
                org.mockito.ArgumentMatchers.eq("donor-1"),
                org.mockito.ArgumentMatchers.eq(false),
                any(DonationRequest.class)))
                .thenReturn(Optional.of(donation("donation-1", "AVAILABLE", null)));

        mockMvc.perform(put("/api/donations/{id}", "donation-1")
                        .principal(donorAuthentication())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType":"BLANKET",
                                  "quantity":2,
                                  "pickupLocation":"Pickup"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.donationId").value("donation-1"));
    }

    @Test
    void putDonationValidatesRequestFields() throws Exception {
        mockMvc.perform(put("/api/donations/{id}", "donation-1")
                        .principal(donorAuthentication())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType":"INVALID",
                                  "quantity":0,
                                  "pickupLocation":""
                                }
                                """))
                .andExpect(status().isBadRequest());

        verify(donationService, never()).updateDonation(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyBoolean(),
                any(DonationRequest.class));
    }

    @Test
    void putDonationReturnsNotFound() throws Exception {
        when(donationService.updateDonation(
                org.mockito.ArgumentMatchers.eq("missing"),
                org.mockito.ArgumentMatchers.eq("donor-1"),
                org.mockito.ArgumentMatchers.eq(false),
                any(DonationRequest.class)))
                .thenReturn(Optional.empty());

        mockMvc.perform(put("/api/donations/{id}", "missing")
                        .principal(donorAuthentication())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType":"BLANKET",
                                  "quantity":1,
                                  "pickupLocation":"Pickup"
                                }
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void postCancellationReturnsDonation() throws Exception {
        when(donationService.cancelDonation("donation-1", "donor-1"))
                .thenReturn(Optional.of(donation("donation-1", "CANCELLED", null)));

        mockMvc.perform(post("/api/donations/{id}/cancel", "donation-1")
                        .principal(donorAuthentication()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void patchStatusUpdatesDonation() throws Exception {
        when(volunteerService.updateDonationStatusAsAdmin(
                org.mockito.ArgumentMatchers.eq("donation-1"),
                any(DonationStatusRequest.class)))
                .thenReturn(Optional.of(donation("donation-1", "ASSIGNED", "volunteer-1")));

        mockMvc.perform(patch("/api/donations/{id}/status", "donation-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "status":"ASSIGNED",
                                  "volunteerId":"volunteer-1"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.volunteerId").value("volunteer-1"));
    }

    @Test
    void patchStatusRejectsUnknownStatus() throws Exception {
        mockMvc.perform(patch("/api/donations/{id}/status", "donation-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"UNKNOWN"}
                                """))
                .andExpect(status().isBadRequest());

        verify(volunteerService, never()).updateDonationStatusAsAdmin(
                org.mockito.ArgumentMatchers.anyString(),
                any(DonationStatusRequest.class));
    }

    @Test
    void patchStatusRequiresVolunteerForAssignment() throws Exception {
        mockMvc.perform(patch("/api/donations/{id}/status", "donation-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"ASSIGNED"}
                                """))
                .andExpect(status().isBadRequest());

        verify(volunteerService, never()).updateDonationStatusAsAdmin(
                org.mockito.ArgumentMatchers.anyString(),
                any(DonationStatusRequest.class));
    }

    @Test
    void patchStatusReturnsNotFound() throws Exception {
        when(volunteerService.updateDonationStatusAsAdmin(
                org.mockito.ArgumentMatchers.eq("missing"),
                any(DonationStatusRequest.class)))
                .thenReturn(Optional.empty());

        mockMvc.perform(patch("/api/donations/{id}/status", "missing")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"CANCELLED"}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void patchStatusReturnsConflictForInvalidTransition() throws Exception {
        when(volunteerService.updateDonationStatusAsAdmin(
                org.mockito.ArgumentMatchers.eq("donation-1"),
                any(DonationStatusRequest.class)))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT));

        mockMvc.perform(patch("/api/donations/{id}/status", "donation-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DISTRIBUTED"}
                                """))
                .andExpect(status().isConflict());
    }

    private static Donation donation(String id, String status, String volunteerId) {
        Donation donation = new Donation();
        donation.setDonationId(id);
        donation.setDonorId("donor-1");
        donation.setDonorName("Donor");
        donation.setItemType("BLANKET");
        donation.setQuantity(2);
        donation.setPickupLocation("Pickup");
        donation.setVolunteerId(volunteerId);
        donation.setStatus(status);
        donation.setCreatedAt(Instant.parse("2026-12-19T10:00:00Z"));
        return donation;
    }

    private static TestingAuthenticationToken donorAuthentication() {
        return new TestingAuthenticationToken("donor-1", null, "ROLE_DONOR");
    }
}
