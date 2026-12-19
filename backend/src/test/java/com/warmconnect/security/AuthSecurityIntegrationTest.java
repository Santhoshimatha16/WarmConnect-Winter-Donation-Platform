package com.warmconnect.security;

import com.warmconnect.TestJwtKey;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.model.Donation;
import com.warmconnect.model.BeneficiaryRequestStatus;
import com.warmconnect.model.DonationStatus;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
    void donationEndpointsRemainPublicForPhaseTwoCompatibility() throws Exception {
        mockMvc.perform(get("/api/donations")).andExpect(status().isOk());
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
        mockMvc.perform(get("/api/admin/beneficiary-requests/{id}/matches", requestId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].donationId").value(donationId));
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
