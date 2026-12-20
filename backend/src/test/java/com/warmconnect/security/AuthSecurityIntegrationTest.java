package com.warmconnect.security;

import com.warmconnect.TestJwtKey;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.model.Donation;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.BeneficiaryRequest;
import com.warmconnect.model.DonationStatus;
import com.warmconnect.model.RequestUrgency;
import com.warmconnect.repository.BeneficiaryRequestRepository;
import com.warmconnect.repository.DonationRepository;
import com.warmconnect.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Import(AuthSecurityIntegrationTest.AdminProbeConfiguration.class)
class AuthSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private DonationRepository donationRepository;
    @Autowired
    private BeneficiaryRequestRepository beneficiaryRequestRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private JwtDecoder jwtDecoder;

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        TestJwtKey.register(registry);
    }

    @Test
    void registrationCreatesBcryptUserWithoutReturningPasswordHash() throws Exception {
        String email = newEmail();
        String password = newPassword();

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody(email, password, UserRole.DONOR)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("DONOR"))
                .andReturn();

        String response = result.getResponse().getContentAsString();
        assertFalse(response.contains("passwordHash"));
        assertFalse(response.contains(password));
        User user = userRepository.findByEmail(email).orElseThrow();
        assertNotEquals(password, user.getPasswordHash());
        assertTrue(user.getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches(password, user.getPasswordHash()));
        String serializedUser = objectMapper.writeValueAsString(user);
        assertFalse(serializedUser.contains("passwordHash"));
        assertFalse(serializedUser.contains(user.getPasswordHash()));
    }

    @Test
    void duplicateEmailIsRejectedCaseInsensitively() throws Exception {
        String email = newEmail();
        String password = newPassword();
        register(email, password, UserRole.BENEFICIARY);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody(email.toUpperCase(), newPassword(),
                                UserRole.DONOR)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Email is already registered"));
    }

    @Test
    void invalidRegistrationInputAndPrivilegedPublicRolesAreRejected() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "",
                                "email", "not-an-email",
                                "phone", "invalid",
                                "password", "short",
                                "role", "DONOR"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Request validation failed"));

        for (UserRole role : new UserRole[] {UserRole.ADMIN, UserRole.VOLUNTEER}) {
            mockMvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody(newEmail(), newPassword(), role)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void loginReturnsSignedJwtWithIdentityAndRoleClaims() throws Exception {
        String email = newEmail();
        String password = newPassword();
        register(email, password, UserRole.BENEFICIARY);

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(email.toUpperCase(), password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.role").value("BENEFICIARY"))
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = response.get("accessToken").stringValue();
        var claims = jwtDecoder.decode(token);
        assertEquals(response.get("userId").stringValue(), claims.getSubject());
        assertEquals(email, claims.getClaimAsString("email"));
        assertEquals("BENEFICIARY", claims.getClaimAsString("role"));
        assertTrue(claims.getExpiresAt().isAfter(Instant.now()));
    }

    @Test
    void incorrectAndUnknownCredentialsHaveTheSameUnauthorizedResponse() throws Exception {
        String email = newEmail();
        register(email, newPassword(), UserRole.DONOR);

        String wrongPasswordResponse = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(email, newPassword())))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownEmailResponse = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(newEmail(), newPassword())))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertEquals(
                "Invalid email or password",
                objectMapper.readTree(wrongPasswordResponse).get("error").stringValue());
        assertEquals(wrongPasswordResponse, unknownEmailResponse);
    }

    @Test
    void meRequiresAValidTokenAndReturnsOnlyAuthenticatedIdentity() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer invalid.token.value"))
                .andExpect(status().isUnauthorized());

        String email = newEmail();
        String password = newPassword();
        register(email, password, UserRole.DONOR);
        String token = login(email, password);

        MvcResult result = mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("DONOR"))
                .andReturn();
        assertFalse(result.getResponse().getContentAsString().contains("passwordHash"));
    }

    @Test
    void adminRoutesRejectAnonymousAndNonAdminButAllowAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/probe"))
                .andExpect(status().isUnauthorized());

        String donorToken = registerAndLogin(UserRole.DONOR);
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());

        User admin = user(UserRole.ADMIN);
        userRepository.save(admin);
        String adminToken = jwtService.createAccessToken(admin).accessToken();
        mockMvc.perform(get("/api/admin/probe")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().string("admin-only"));
    }

    @Test
    void statisticsEndpointsEnforceRolesAndScopeDonorDataToJwtIdentity() throws Exception {
        String firstDonorToken = registerAndLogin(UserRole.DONOR);
        String secondDonorToken = registerAndLogin(UserRole.DONOR);
        String volunteerToken = tokenFor(UserRole.VOLUNTEER);
        String beneficiaryToken = registerAndLogin(UserRole.BENEFICIARY);
        String adminToken = tokenFor(UserRole.ADMIN);

        mockMvc.perform(get("/api/donors/me/statistics"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/donations")
                        .header("Authorization", "Bearer " + secondDonorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/donors/me/statistics")
                        .header("Authorization", "Bearer " + secondDonorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDonations").value(1));
        mockMvc.perform(get("/api/donors/me/statistics")
                        .header("Authorization", "Bearer " + firstDonorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDonations").value(0));
        mockMvc.perform(get("/api/volunteers/me/statistics")
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDonationsHandled").value(0));
        mockMvc.perform(get("/api/beneficiary/me/statistics")
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRequests").value(0));
        mockMvc.perform(get("/api/admin/statistics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDonations").value(
                        org.hamcrest.Matchers.greaterThan(0)));

        mockMvc.perform(get("/api/admin/statistics")
                        .header("Authorization", "Bearer " + firstDonorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/donors/me/statistics")
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/volunteers/me/statistics")
                        .header("Authorization", "Bearer " + firstDonorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/beneficiary/me/statistics")
                        .header("Authorization", "Bearer " + firstDonorToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void notificationEndpointsAreRoleProtectedAndScopedToTheAuthenticatedUser()
            throws Exception {
        String donorToken = registerAndLogin(UserRole.DONOR);
        String beneficiaryToken = registerAndLogin(UserRole.BENEFICIARY);
        User volunteer = user(UserRole.VOLUNTEER);
        userRepository.save(volunteer);
        String volunteerToken = jwtService.createAccessToken(volunteer).accessToken();
        User admin = user(UserRole.ADMIN);
        userRepository.save(admin);
        String adminToken = jwtService.createAccessToken(admin).accessToken();

        MvcResult createdDonation = mockMvc.perform(post("/api/donations")
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isCreated())
                .andReturn();
        mockMvc.perform(post("/api/donations")
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isCreated());

        MvcResult donorNotifications = mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("DONATION_CREATED"))
                .andExpect(jsonPath("$[0].recipientId").doesNotExist())
                .andReturn();
        JsonNode notifications = objectMapper.readTree(
                donorNotifications.getResponse().getContentAsString());
        String notificationId = notifications.get(0).get("notificationId").stringValue();

        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("New donation"));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/notifications/{id}/read", notificationId)
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/notifications/{id}/read", notificationId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(get("/api/notifications/unread-count")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/notifications/read-all")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.markedRead").value(1));
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized());
        assertTrue(createdDonation.getResponse().getContentAsString()
                .contains("\"itemType\":\"BLANKET\""));
    }

    @Test
    void donationEndpointsRequireAuthenticationAndCorrectRole() throws Exception {
        mockMvc.perform(post("/api/donations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/donations")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/donations")
                        .header("Authorization", "Bearer invalid.token.value"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/donations/mine")).andExpect(status().isUnauthorized());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .head("/api/donations"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/donations/unmatched/path"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/donations/{id}", "missing"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/donations/{id}", "missing")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/donations/{id}/cancel", "missing"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/donations/{id}/status", "missing")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isUnauthorized());

        User volunteer = user(UserRole.VOLUNTEER);
        User beneficiary = user(UserRole.BENEFICIARY);
        User admin = user(UserRole.ADMIN);
        userRepository.save(volunteer);
        userRepository.save(beneficiary);
        userRepository.save(admin);
        for (User nonDonor : List.of(volunteer, beneficiary, admin)) {
            String token = jwtService.createAccessToken(nonDonor).accessToken();
            mockMvc.perform(post("/api/donations")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(donationBody()))
                    .andExpect(status().isForbidden());
        }
        String volunteerToken = jwtService.createAccessToken(volunteer).accessToken();
        mockMvc.perform(get("/api/donations/mine")
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/donations")
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/donations/{id}/status", "missing")
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isForbidden());
        String adminToken = jwtService.createAccessToken(admin).accessToken();
        mockMvc.perform(post("/api/donations")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/donations/{id}/status", "missing")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void donorsOwnTheirDonationsAndCanEditOrCancelOnlyUnmatchedAvailableOnes()
            throws Exception {
        User donor = user(UserRole.DONOR);
        User otherDonor = user(UserRole.DONOR);
        User admin = user(UserRole.ADMIN);
        userRepository.save(donor);
        userRepository.save(otherDonor);
        userRepository.save(admin);
        String donorToken = jwtService.createAccessToken(donor).accessToken();
        String otherToken = jwtService.createAccessToken(otherDonor).accessToken();
        String adminToken = jwtService.createAccessToken(admin).accessToken();

        MvcResult ownCreated = mockMvc.perform(post("/api/donations")
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "donorId":"forged-owner",
                                  "donorName":"Forged Donor",
                                  "itemType":"BLANKET",
                                  "quantity":2,
                                  "pickupLocation":"North"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.donorId").value(donor.getUserId()))
                .andExpect(jsonPath("$.donorName").value(donor.getFullName()))
                .andReturn();
        String ownId = objectMapper.readTree(
                        ownCreated.getResponse().getContentAsString())
                .get("donationId").stringValue();

        MvcResult otherCreated = mockMvc.perform(post("/api/donations")
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isCreated())
                .andReturn();
        String otherId = objectMapper.readTree(
                        otherCreated.getResponse().getContentAsString())
                .get("donationId").stringValue();
        donationRepository.save(availableDonation("legacy-" + UUID.randomUUID()));

        MvcResult mine = mockMvc.perform(get("/api/donations/mine")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode mineItems = objectMapper.readTree(mine.getResponse().getContentAsString());
        assertEquals(1, mineItems.size());
        assertEquals(ownId, mineItems.get(0).get("donationId").stringValue());
        mockMvc.perform(get("/api/donations/{id}", ownId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pickupLocation").value("North"));
        mockMvc.perform(get("/api/donations/{id}", otherId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/donations/{id}", otherId)
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/donations/{id}/cancel", otherId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/donations/{id}", ownId)
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "donorName":"Changed Name",
                                  "donorId":"other-user",
                                  "itemType":"JACKET",
                                  "quantity":3,
                                  "pickupLocation":"South"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.donorId").value(donor.getUserId()))
                .andExpect(jsonPath("$.donorName").value(donor.getFullName()))
                .andExpect(jsonPath("$.itemType").value("JACKET"));

        for (String status : List.of("ASSIGNED", "PICKED_UP", "DISTRIBUTED", "CANCELLED")) {
            String id = "uneditable-" + status + "-" + UUID.randomUUID();
            Donation nonAvailable = availableDonation(id);
            nonAvailable.setDonorId(donor.getUserId());
            nonAvailable.setStatus(status);
            donationRepository.save(nonAvailable);
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .put("/api/donations/{id}", id)
                            .header("Authorization", "Bearer " + donorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(donationBody()))
                    .andExpect(status().isConflict());
            mockMvc.perform(post("/api/donations/{id}/cancel", id)
                            .header("Authorization", "Bearer " + donorToken))
                    .andExpect(status().isConflict());
        }
        String matchedId = "matched-" + UUID.randomUUID();
        Donation matched = availableDonation(matchedId);
        matched.setDonorId(donor.getUserId());
        matched.setMatchedRequestId("request-1");
        donationRepository.save(matched);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/donations/{id}", matchedId)
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/donations/{id}/cancel", matchedId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/donations/{id}/cancel", ownId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(get("/api/donations")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/donations/{id}", otherId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/donations/{id}", otherId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(donationBody()))
                .andExpect(status().isOk());
    }

    @Test
    void volunteerEndpointsRequireVolunteerRoleAndScopeAssignmentsToOwnUserId()
            throws Exception {
        mockMvc.perform(get("/api/volunteers/me/profile"))
                .andExpect(status().isUnauthorized());

        User donor = user(UserRole.DONOR);
        userRepository.save(donor);
        String donorToken = jwtService.createAccessToken(donor).accessToken();
        mockMvc.perform(get("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer invalid.token.value"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "available":true,
                                  "serviceAreas":[],
                                  "maxActiveAssignments":0
                                }
                                """))
                .andExpect(status().isForbidden());

        User volunteer = user(UserRole.VOLUNTEER);
        userRepository.save(volunteer);
        String volunteerToken = jwtService.createAccessToken(volunteer).accessToken();
        mockMvc.perform(post("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "available":true,
                                  "serviceAreas":[],
                                  "maxActiveAssignments":0
                                }
                                """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "available":true,
                                  "serviceAreas":["North"],
                                  "maxActiveAssignments":2
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.volunteerId").value(volunteer.getUserId()));

        String ownDonationId = "own-assignment-" + UUID.randomUUID();
        String otherDonationId = "other-assignment-" + UUID.randomUUID();
        donationRepository.save(donation(ownDonationId, volunteer.getUserId()));
        donationRepository.save(donation(otherDonationId, "different-volunteer"));

        mockMvc.perform(get("/api/volunteers/me/donations")
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].donationId").value(ownDonationId))
                .andExpect(jsonPath("$[1]").doesNotExist());

        mockMvc.perform(post("/api/volunteers/me/donations/{id}/pickup", ownDonationId)
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKED_UP"));
        mockMvc.perform(post("/api/volunteers/me/donations/{id}/pickup", otherDonationId)
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void pickupSchedulingEnforcesRolesConflictsAndValidProgressTransitions()
            throws Exception {
        User volunteer = user(UserRole.VOLUNTEER);
        User otherVolunteer = user(UserRole.VOLUNTEER);
        User admin = user(UserRole.ADMIN);
        User donor = user(UserRole.DONOR);
        userRepository.save(volunteer);
        userRepository.save(otherVolunteer);
        userRepository.save(admin);
        userRepository.save(donor);
        String volunteerToken = jwtService.createAccessToken(volunteer).accessToken();
        String otherVolunteerToken =
                jwtService.createAccessToken(otherVolunteer).accessToken();
        String adminToken = jwtService.createAccessToken(admin).accessToken();
        String donorToken = jwtService.createAccessToken(donor).accessToken();

        mockMvc.perform(post("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "available":true,
                                  "serviceAreas":["North"],
                                  "maxActiveAssignments":3
                                }
                                """))
                .andExpect(status().isCreated());

        String firstDonationId = "scheduled-1-" + UUID.randomUUID();
        String secondDonationId = "scheduled-2-" + UUID.randomUUID();
        donationRepository.save(donation(firstDonationId, volunteer.getUserId()));
        donationRepository.save(donation(secondDonationId, volunteer.getUserId()));
        String scheduledAt = Instant.now().plusSeconds(7200)
                .truncatedTo(ChronoUnit.MINUTES)
                .toString();
        String scheduleBody = objectMapper.writeValueAsString(
                Map.of("scheduledAt", scheduledAt));
        mockMvc.perform(post("/api/admin/donations/{id}/pickup-schedule", firstDonationId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "scheduledAt",
                                Instant.now().plusSeconds(120).plusSeconds(1).toString()))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/admin/donations/{id}/pickup-schedule", firstDonationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/donations/{id}/pickup-schedule", firstDonationId)
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/donations/{id}/pickup-schedule", firstDonationId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pickupScheduleStatus").value("SCHEDULED"))
                .andExpect(jsonPath("$.pickupLocation").value("North"));
        mockMvc.perform(post("/api/admin/donations/{id}/pickup-schedule", secondDonationId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/volunteers/me/pickup-schedule"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/volunteers/me/pickup-schedule")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/volunteers/me/pickup-schedule")
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].donationId").value(firstDonationId));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/volunteers/me/pickup-schedule/{id}/status", firstDonationId)
                        .header("Authorization", "Bearer " + otherVolunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/volunteers/me/pickup-schedule/{id}/status", firstDonationId)
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/volunteers/me/pickup-schedule/{id}/status", firstDonationId)
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pickupScheduleStatus").value("IN_PROGRESS"));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/volunteers/me/pickup-schedule/{id}/status", firstDonationId)
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.donationStatus").value("PICKED_UP"))
                .andExpect(jsonPath("$.pickupScheduleStatus").value("COMPLETED"));

        mockMvc.perform(post("/api/admin/donations/{id}/pickup-schedule", secondDonationId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody))
                .andExpect(status().isCreated());
        mockMvc.perform(post(
                        "/api/volunteers/me/donations/{id}/pickup", secondDonationId)
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isConflict());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/volunteers/me/pickup-schedule/{id}/status", secondDonationId)
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post(
                        "/api/volunteers/me/donations/{id}/pickup", secondDonationId)
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PICKED_UP"));
    }

    @Test
    void adminCanProvisionVolunteerButDonorCannotManageVolunteers() throws Exception {
        User donor = user(UserRole.DONOR);
        userRepository.save(donor);
        String donorToken = jwtService.createAccessToken(donor).accessToken();
        mockMvc.perform(get("/api/admin/volunteers")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());

        User admin = user(UserRole.ADMIN);
        userRepository.save(admin);
        String adminToken = jwtService.createAccessToken(admin).accessToken();
        String email = newEmail();
        String password = newPassword();
        MvcResult result = mockMvc.perform(post("/api/admin/volunteers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Provisioned Volunteer",
                                "email", email,
                                "phone", "+14155550123",
                                "password", password,
                                "serviceAreas", List.of("North"),
                                "maxActiveAssignments", 3))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.available").value(true))
                .andReturn();

        assertFalse(result.getResponse().getContentAsString().contains(password));
        User provisioned = userRepository.findByEmail(email).orElseThrow();
        assertEquals(UserRole.VOLUNTEER, provisioned.getRole());
        assertTrue(passwordEncoder.matches(password, provisioned.getPasswordHash()));

        String donationId = "admin-assignment-" + UUID.randomUUID();
        donationRepository.save(availableDonation(donationId));
        mockMvc.perform(post("/api/admin/donations/{id}/assignment", donationId)
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "volunteerId", provisioned.getUserId()))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/donations/{id}/assignment", donationId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "volunteerId", provisioned.getUserId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.donationId").value(donationId))
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void volunteerServiceAreasAreOwnedAdminManagedAndMatchPickupAddressText()
            throws Exception {
        String serviceArea = "Location-Zone-" + UUID.randomUUID();
        String normalizedServiceArea = serviceArea.toLowerCase().replace('-', ' ');
        String pickupAddress = "42 Main Road, " + serviceArea.toUpperCase();
        User volunteer = user(UserRole.VOLUNTEER);
        User otherVolunteer = user(UserRole.VOLUNTEER);
        User donor = user(UserRole.DONOR);
        User admin = user(UserRole.ADMIN);
        userRepository.save(volunteer);
        userRepository.save(otherVolunteer);
        userRepository.save(donor);
        userRepository.save(admin);
        String volunteerToken = jwtService.createAccessToken(volunteer).accessToken();
        String otherVolunteerToken =
                jwtService.createAccessToken(otherVolunteer).accessToken();
        String donorToken = jwtService.createAccessToken(donor).accessToken();
        String adminToken = jwtService.createAccessToken(admin).accessToken();

        mockMvc.perform(get("/api/admin/volunteers/eligible")
                        .param("pickupLocation", "North Shore"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "available":true,
                                  "serviceAreas":["!!!"],
                                  "maxActiveAssignments":3
                                }
                                """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "available", true,
                                "serviceAreas", List.of(serviceArea),
                                "maxActiveAssignments", 3))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.serviceAreas[0]").value(normalizedServiceArea));
        mockMvc.perform(post("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + otherVolunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "available":true,
                                  "serviceAreas":["South Bay"],
                                  "maxActiveAssignments":3
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "available", true,
                                "serviceAreas", List.of(serviceArea, "West End"),
                                "maxActiveAssignments", 3))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceAreas[0]").value(normalizedServiceArea))
                .andExpect(jsonPath("$.serviceAreas[1]").value("west end"));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/volunteers/{id}/profile", otherVolunteer.getUserId())
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "available":true,
                                  "serviceAreas":["South Bay"],
                                  "maxActiveAssignments":3
                                }
                                """))
                .andExpect(status().isForbidden());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/volunteers/{id}/profile", otherVolunteer.getUserId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "available":true,
                                  "serviceAreas":["South Bay"],
                                  "maxActiveAssignments":3
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceAreas[0]").value("south bay"));
        mockMvc.perform(get("/api/admin/volunteers")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());
        MvcResult profileListResult = mockMvc.perform(get("/api/admin/volunteers")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode profileList = objectMapper.readTree(
                profileListResult.getResponse().getContentAsString());
        boolean adminCanViewServiceAreas = false;
        for (JsonNode profile : profileList) {
            if (volunteer.getUserId().equals(profile.get("volunteerId").stringValue())
                    && normalizedServiceArea.equals(
                    profile.get("serviceAreas").get(0).stringValue())) {
                adminCanViewServiceAreas = true;
                break;
            }
        }
        assertTrue(adminCanViewServiceAreas);
        mockMvc.perform(get("/api/admin/volunteers/eligible")
                        .param("pickupLocation", "   ")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/volunteers/eligible")
                        .param("pickupLocation", "!!!")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/volunteers/eligible")
                        .param("pickupLocation", "x".repeat(501))
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/volunteers/eligible")
                        .param("pickupLocation", "North Shore")
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isForbidden());

        Donation available = availableDonation("location-match-" + UUID.randomUUID());
        available.setPickupLocation(pickupAddress);
        donationRepository.save(available);
        MvcResult eligibleResult = mockMvc.perform(get("/api/admin/volunteers/eligible")
                        .param("pickupLocation", pickupAddress)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode eligible = objectMapper.readTree(
                eligibleResult.getResponse().getContentAsString());
        assertEquals(1, eligible.size());
        assertEquals(volunteer.getUserId(), eligible.get(0).get("volunteerId").stringValue());
        assertEquals(DonationStatus.AVAILABLE.name(),
                donationRepository.findById(available.getDonationId()).orElseThrow().getStatus());
        mockMvc.perform(post(
                        "/api/admin/donations/{id}/assignment", available.getDonationId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "volunteerId", volunteer.getUserId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void beneficiaryRequestEndpointsUseJwtIdentityAndEnforceRoles() throws Exception {
        String requestBody = """
                {
                  "beneficiaryId":"untrusted-client-id",
                  "itemType":"BLANKET",
                  "quantity":2,
                  "deliveryLocation":"North",
                  "urgency":"HIGH"
                }
                """;
        mockMvc.perform(post("/api/beneficiary/requests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isUnauthorized());

        User donor = user(UserRole.DONOR);
        userRepository.save(donor);
        String donorToken = jwtService.createAccessToken(donor).accessToken();
        mockMvc.perform(get("/api/beneficiary/requests")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());

        User beneficiary = user(UserRole.BENEFICIARY);
        userRepository.save(beneficiary);
        String beneficiaryToken = jwtService.createAccessToken(beneficiary).accessToken();
        MvcResult created = mockMvc.perform(post("/api/beneficiary/requests")
                        .header("Authorization", "Bearer " + beneficiaryToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.beneficiaryId").value(beneficiary.getUserId()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();

        String requestId = objectMapper.readTree(
                        created.getResponse().getContentAsString())
                .get("requestId").stringValue();
        mockMvc.perform(get("/api/beneficiary/requests")
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get("/api/beneficiary/requests/{id}", requestId)
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value(requestId));

        MvcResult cancellable = mockMvc.perform(post("/api/beneficiary/requests")
                        .header("Authorization", "Bearer " + beneficiaryToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andReturn();
        String cancellableId = objectMapper.readTree(
                        cancellable.getResponse().getContentAsString())
                .get("requestId").stringValue();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/beneficiary/requests/{id}/cancel", cancellableId)
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/approve", requestId)
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isForbidden());

        User otherBeneficiary = user(UserRole.BENEFICIARY);
        userRepository.save(otherBeneficiary);
        String otherToken = jwtService.createAccessToken(otherBeneficiary).accessToken();
        mockMvc.perform(get("/api/beneficiary/requests/{id}", requestId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/approve", requestId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());

        User admin = user(UserRole.ADMIN);
        userRepository.save(admin);
        String adminToken = jwtService.createAccessToken(admin).accessToken();
        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/approve", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedBy").value(admin.getUserId()));
        mockMvc.perform(get("/api/admin/beneficiary-requests?status=APPROVED")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        assertEquals(
                BeneficiaryRequestStatus.APPROVED,
                beneficiaryRequestRepository.findById(requestId).orElseThrow().getStatus());
    }

    @Test
    void invalidBeneficiaryRequestIsRejectedByValidation() throws Exception {
        User beneficiary = user(UserRole.BENEFICIARY);
        userRepository.save(beneficiary);
        String token = jwtService.createAccessToken(beneficiary).accessToken();

        mockMvc.perform(post("/api/beneficiary/requests")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType":"FOOD",
                                  "quantity":0,
                                  "deliveryLocation":"",
                                  "urgency":"HIGH"
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void approvedRequestCanBeMatchedButOnlyFulfilledAfterDonationDistribution()
            throws Exception {
        User beneficiary = user(UserRole.BENEFICIARY);
        User admin = user(UserRole.ADMIN);
        userRepository.save(beneficiary);
        userRepository.save(admin);
        String beneficiaryToken = jwtService.createAccessToken(beneficiary).accessToken();
        String adminToken = jwtService.createAccessToken(admin).accessToken();
        String donationId = "request-match-" + UUID.randomUUID();
        Donation matchingDonation = availableDonation(donationId);
        matchingDonation.setQuantity(2);
        donationRepository.save(matchingDonation);

        MvcResult created = mockMvc.perform(post("/api/beneficiary/requests")
                        .header("Authorization", "Bearer " + beneficiaryToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType":"BLANKET",
                                  "quantity":2,
                                  "deliveryLocation":"North",
                                  "urgency":"HIGH"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String requestId = objectMapper.readTree(
                        created.getResponse().getContentAsString())
                .get("requestId").stringValue();

        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/approve", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        MvcResult matchesResult = mockMvc.perform(
                        get("/api/admin/beneficiary-requests/{id}/matches", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode matches = objectMapper.readTree(
                matchesResult.getResponse().getContentAsString());
        boolean containsMatchedDonation = false;
        for (JsonNode candidate : matches) {
            if (donationId.equals(candidate.get("donationId").stringValue())) {
                containsMatchedDonation = true;
                break;
            }
        }
        assertTrue(containsMatchedDonation);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/beneficiary-requests/{id}/match", requestId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "donationId", donationId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchedDonationId").value(donationId));
        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/fulfill", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());

        donationRepository.updateStatus(
                donationId,
                DonationStatus.AVAILABLE,
                DonationStatus.ASSIGNED,
                "volunteer-for-request",
                false).orElseThrow();
        donationRepository.updateStatus(
                donationId,
                DonationStatus.ASSIGNED,
                DonationStatus.PICKED_UP,
                null,
                false).orElseThrow();
        donationRepository.updateStatus(
                donationId,
                DonationStatus.PICKED_UP,
                DonationStatus.DISTRIBUTED,
                null,
                false).orElseThrow();
        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/fulfill", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FULFILLED"))
                .andExpect(jsonPath("$.fulfilledBy").value(admin.getUserId()));
    }

    @Test
    void adminRejectionRequiresAReasonAndCannotBeRepeated() throws Exception {
        User beneficiary = user(UserRole.BENEFICIARY);
        User admin = user(UserRole.ADMIN);
        userRepository.save(beneficiary);
        userRepository.save(admin);
        String beneficiaryToken = jwtService.createAccessToken(beneficiary).accessToken();
        String adminToken = jwtService.createAccessToken(admin).accessToken();
        MvcResult created = mockMvc.perform(post("/api/beneficiary/requests")
                        .header("Authorization", "Bearer " + beneficiaryToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "itemType":"JACKET",
                                  "quantity":1,
                                  "deliveryLocation":"South",
                                  "urgency":"MEDIUM"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String requestId = objectMapper.readTree(
                        created.getResponse().getContentAsString())
                .get("requestId").stringValue();

        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/reject", requestId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason":" "}
                                """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/reject", requestId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason":"Request does not meet the current criteria"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason")
                        .value("Request does not meet the current criteria"));
        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/approve", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    @Test
    void imageUploadsEnforceOwnershipRolesAndKeepStorageKeysPrivate() throws Exception {
        User donor = user(UserRole.DONOR);
        User otherDonor = user(UserRole.DONOR);
        User volunteer = user(UserRole.VOLUNTEER);
        User beneficiary = user(UserRole.BENEFICIARY);
        User otherBeneficiary = user(UserRole.BENEFICIARY);
        User admin = user(UserRole.ADMIN);
        for (User user : List.of(donor, otherDonor, volunteer, beneficiary,
                otherBeneficiary, admin)) {
            userRepository.save(user);
        }
        String donorToken = jwtService.createAccessToken(donor).accessToken();
        String otherDonorToken = jwtService.createAccessToken(otherDonor).accessToken();
        String volunteerToken = jwtService.createAccessToken(volunteer).accessToken();
        String beneficiaryToken = jwtService.createAccessToken(beneficiary).accessToken();
        String otherBeneficiaryToken = jwtService.createAccessToken(otherBeneficiary).accessToken();
        String adminToken = jwtService.createAccessToken(admin).accessToken();

        String donationId = "image-donation-" + UUID.randomUUID();
        Donation donation = availableDonation(donationId);
        donation.setDonorId(donor.getUserId());
        donation.setVolunteerId(volunteer.getUserId());
        donationRepository.save(donation);
        MockMultipartFile donationImage = new MockMultipartFile(
                "image", "../../private-name.png", "image/png", pngSignature());

        mockMvc.perform(multipart("/api/donations/{id}/image", donationId)
                        .file(donationImage))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/donations/{id}/image", donationId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/donations/{id}/image", donationId)
                        .file(donationImage)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageAvailable").value(true))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("private-name"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("imageKey"))));
        mockMvc.perform(multipart("/api/donations/{id}/image", donationId)
                        .file(donationImage)
                        .header("Authorization", "Bearer " + otherDonorToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/donations/{id}/image", donationId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(pngSignature()));
        mockMvc.perform(get("/api/donations/{id}/image", donationId)
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/donations/{id}/image", donationId)
                        .header("Authorization", "Bearer " + otherDonorToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/donations/{id}/image", donationId)
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/donations/{id}/image", donationId)
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/donations/{id}/image", donationId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/donations/{id}", donationId)
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageAvailable").value(true))
                .andExpect(jsonPath("$.imageKey").doesNotExist());

        BeneficiaryRequest request = new BeneficiaryRequest();
        request.setRequestId("image-request-" + UUID.randomUUID());
        request.setBeneficiaryId(beneficiary.getUserId());
        request.setItemType("BLANKET");
        request.setQuantity(1);
        request.setDeliveryLocation("North");
        request.setUrgency(RequestUrgency.MEDIUM);
        request.setStatus(BeneficiaryRequestStatus.PENDING);
        request.setCreatedAt(Instant.now());
        request.setUpdatedAt(Instant.now());
        beneficiaryRequestRepository.save(request);
        MockMultipartFile requestImage = new MockMultipartFile(
                "image", "request.webp", "image/png", pngSignature());

        mockMvc.perform(multipart(
                        "/api/beneficiary/requests/{id}/image", request.getRequestId())
                        .file(requestImage)
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageAvailable").value(true));
        mockMvc.perform(get(
                        "/api/beneficiary/requests/{id}/image", request.getRequestId())
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isOk())
                .andExpect(content().bytes(pngSignature()));
        mockMvc.perform(get(
                        "/api/beneficiary/requests/{id}/image", request.getRequestId())
                        .header("Authorization", "Bearer " + otherBeneficiaryToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(multipart(
                        "/api/beneficiary/requests/{id}/image", request.getRequestId())
                        .file(requestImage)
                        .header("Authorization", "Bearer " + otherBeneficiaryToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(
                        "/api/admin/beneficiary-requests/{id}/image", request.getRequestId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get(
                        "/api/admin/beneficiary-requests/{id}/image", request.getRequestId())
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/beneficiary/requests/{id}", request.getRequestId())
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageAvailable").value(true))
                .andExpect(jsonPath("$.imageKey").doesNotExist());
    }

    @Test
    void imageUploadsRejectUnsupportedTypesAndOversizedFiles() throws Exception {
        User donor = user(UserRole.DONOR);
        userRepository.save(donor);
        String donorToken = jwtService.createAccessToken(donor).accessToken();
        Donation donation = availableDonation("invalid-image-" + UUID.randomUUID());
        donation.setDonorId(donor.getUserId());
        donationRepository.save(donation);

        mockMvc.perform(multipart(
                        "/api/donations/{id}/image", donation.getDonationId())
                        .file(new MockMultipartFile(
                                "image", "image.png", "image/png", "not a png".getBytes()))
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isUnsupportedMediaType());

        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(pngSignature(), 0, oversized, 0, pngSignature().length);
        mockMvc.perform(multipart(
                        "/api/donations/{id}/image", donation.getDonationId())
                        .file(new MockMultipartFile(
                                "image", "large.png", "image/png", oversized))
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isPayloadTooLarge());
        assertFalse(donationRepository.findById(donation.getDonationId())
                .orElseThrow().isImageAvailable());
    }

    @Test
    void unmappedApiAndNonApiRoutesFailClosed() throws Exception {
        String donorToken = tokenFor(UserRole.DONOR);
        mockMvc.perform(get("/api/unmapped-endpoint"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/unmapped-endpoint")
                        .header("Authorization", "Bearer " + donorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/unmapped-public-route"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void endToEndMatchedDonationDistributionNotifiesBeneficiaryAndDonor() throws Exception {
        User donor = user(UserRole.DONOR);
        User volunteer = user(UserRole.VOLUNTEER);
        User beneficiary = user(UserRole.BENEFICIARY);
        User admin = user(UserRole.ADMIN);
        for (User account : List.of(donor, volunteer, beneficiary, admin)) {
            userRepository.save(account);
        }
        String donorToken = jwtService.createAccessToken(donor).accessToken();
        String volunteerToken = jwtService.createAccessToken(volunteer).accessToken();
        String beneficiaryToken = jwtService.createAccessToken(beneficiary).accessToken();
        String adminToken = jwtService.createAccessToken(admin).accessToken();

        // Create volunteer profile
        mockMvc.perform(post("/api/volunteers/me/profile")
                        .header("Authorization", "Bearer " + volunteerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available":true,"serviceAreas":["Downtown"],"maxActiveAssignments":3}
                                """))
                .andExpect(status().isCreated());

        // Donor creates donation
        MvcResult donationResult = mockMvc.perform(post("/api/donations")
                        .header("Authorization", "Bearer " + donorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"itemType":"BLANKET","quantity":3,"pickupLocation":"123 Downtown St"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String donationId = objectMapper.readTree(
                donationResult.getResponse().getContentAsString()).get("donationId").stringValue();

        // Beneficiary submits request
        MvcResult requestResult = mockMvc.perform(post("/api/beneficiary/requests")
                        .header("Authorization", "Bearer " + beneficiaryToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"itemType":"BLANKET","quantity":2,"deliveryLocation":"Downtown Shelter","urgency":"HIGH"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String requestId = objectMapper.readTree(
                requestResult.getResponse().getContentAsString()).get("requestId").stringValue();

        // Admin approves and matches
        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/approve", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/admin/beneficiary-requests/{id}/match", requestId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("donationId", donationId))))
                .andExpect(status().isOk());

        // Admin assigns volunteer, volunteer picks up, admin marks distributed
        mockMvc.perform(post("/api/admin/donations/{id}/assignment", donationId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("volunteerId", volunteer.getUserId()))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/volunteers/me/donations/{id}/pickup", donationId)
                        .header("Authorization", "Bearer " + volunteerToken))
                .andExpect(status().isOk());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/donations/{id}/status", donationId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DISTRIBUTED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISTRIBUTED"));

        // Verify beneficiary received DONATION_DISTRIBUTED notification
        MvcResult beneficiaryNotifications = mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + beneficiaryToken))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(beneficiaryNotifications.getResponse().getContentAsString()
                .contains("DONATION_DISTRIBUTED"));

        // Admin fulfills request
        mockMvc.perform(post("/api/admin/beneficiary-requests/{id}/fulfill", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FULFILLED"));
    }

    private static byte[] pngSignature() {
        return new byte[] {
                (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A
        };
    }

    private Donation donation(String id, String volunteerId) {
        Donation donation = new Donation();
        donation.setDonationId(id);
        donation.setDonorName("Private donor");
        donation.setItemType("BLANKET");
        donation.setQuantity(1);
        donation.setPickupLocation("North");
        donation.setVolunteerId(volunteerId);
        donation.setStatus("ASSIGNED");
        donation.setCreatedAt(Instant.now());
        return donation;
    }

    private Donation availableDonation(String id) {
        Donation donation = donation(id, null);
        donation.setStatus("AVAILABLE");
        return donation;
    }

    private static String donationBody() {
        return """
                {
                  "itemType":"BLANKET",
                  "quantity":1,
                  "pickupLocation":"North"
                }
                """;
    }

    private void register(String email, String password, UserRole role) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody(email, password, role)))
                .andExpect(status().isCreated());
    }

    private String registerAndLogin(UserRole role) throws Exception {
        String email = newEmail();
        String password = newPassword();
        register(email, password, role);
        return login(email, password);
    }

    private String tokenFor(UserRole role) {
        User user = user(role);
        userRepository.save(user);
        return jwtService.createAccessToken(user).accessToken();
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").stringValue();
    }

    private String registerBody(String email, String password, UserRole role)
            throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "fullName", "WarmConnect User",
                "email", email,
                "phone", "+14155550123",
                "password", password,
                "role", role.name()));
    }

    private String loginBody(String email, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", password));
    }

    private User user(UserRole role) {
        User user = new User();
        user.setUserId(UUID.randomUUID().toString());
        user.setFullName("Privileged Test User");
        user.setEmail(newEmail());
        user.setPasswordHash(passwordEncoder.encode(newPassword()));
        user.setPhone("+14155550123");
        user.setRole(role);
        user.setEnabled(true);
        user.setCreatedAt(Instant.now());
        return user;
    }

    private static String newEmail() {
        return "user-" + UUID.randomUUID() + "@example.org";
    }

    private static String newPassword() {
        return "Aa1!" + UUID.randomUUID().toString().replace("-", "x");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class AdminProbeConfiguration {

        @Bean
        AdminProbeController adminProbeController() {
            return new AdminProbeController();
        }
    }

    @RestController
    static class AdminProbeController {

        @GetMapping("/api/admin/probe")
        String probe() {
            return "admin-only";
        }
    }
}
