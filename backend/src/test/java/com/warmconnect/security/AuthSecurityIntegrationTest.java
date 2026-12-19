package com.warmconnect.security;

import com.warmconnect.TestJwtKey;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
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
