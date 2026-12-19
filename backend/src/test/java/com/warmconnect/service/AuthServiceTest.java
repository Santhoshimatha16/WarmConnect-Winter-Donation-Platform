package com.warmconnect.service;

import com.warmconnect.dto.AuthResponse;
import com.warmconnect.dto.LoginRequest;
import com.warmconnect.dto.RegisterRequest;
import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.UserRepository;
import com.warmconnect.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        jwtService = mock(JwtService.class);
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
    }

    @Test
    void registrationStoresOnlyBcryptPasswordHashAndNormalizesEmail() {
        String password = newPassword();
        when(userRepository.findByEmail("person@example.org")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation ->
                invocation.getArgument(0));

        var result = authService.register(new RegisterRequest(
                "  New Donor  ",
                " PERSON@EXAMPLE.ORG ",
                "+14155550123",
                password,
                UserRole.DONOR));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User savedUser = userCaptor.getValue();
        assertEquals("New Donor", savedUser.getFullName());
        assertEquals("person@example.org", savedUser.getEmail());
        assertEquals(UserRole.DONOR, savedUser.getRole());
        assertTrue(savedUser.isEnabled());
        assertNotEquals(password, savedUser.getPasswordHash());
        assertTrue(savedUser.getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches(password, savedUser.getPasswordHash()));
        assertEquals(savedUser.getUserId(), result.userId());
    }

    @Test
    void registrationRejectsExistingEmail() {
        User existing = user("person@example.org", UserRole.DONOR);
        when(userRepository.findByEmail("person@example.org"))
                .thenReturn(Optional.of(existing));

        assertThrows(DuplicateEmailException.class, () -> authService.register(
                new RegisterRequest(
                        "Another Donor",
                        "person@example.org",
                        "+14155550123",
                        newPassword(),
                        UserRole.DONOR)));

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void publicRegistrationCannotCreateAdminOrVolunteer() {
        for (UserRole role : new UserRole[] {UserRole.ADMIN, UserRole.VOLUNTEER}) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> authService.register(new RegisterRequest(
                            "Privileged User",
                            "privileged-" + role.name().toLowerCase() + "@example.org",
                            "+14155550123",
                            newPassword(),
                            role)));
            assertEquals(HttpStatus.BAD_REQUEST.value(), exception.getStatusCode().value());
        }
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void successfulLoginIssuesJwtForNormalizedEmail() {
        String password = newPassword();
        User existing = user("person@example.org", UserRole.BENEFICIARY);
        existing.setPasswordHash(passwordEncoder.encode(password));
        when(userRepository.findByEmail("person@example.org"))
                .thenReturn(Optional.of(existing));
        AuthResponse response = new AuthResponse(
                "signed-token", "Bearer", 900, existing.getUserId(),
                existing.getEmail(), existing.getRole());
        when(jwtService.createAccessToken(existing)).thenReturn(response);

        AuthResponse result = authService.login(
                new LoginRequest(" PERSON@EXAMPLE.ORG ", password));

        assertEquals(response, result);
        verify(jwtService).createAccessToken(existing);
    }

    @Test
    void loginRejectsUnknownEmailAndWrongPasswordWithSameResponse() {
        when(userRepository.findByEmail("missing@example.org"))
                .thenReturn(Optional.empty());
        User existing = user("person@example.org", UserRole.DONOR);
        existing.setPasswordHash(passwordEncoder.encode(newPassword()));
        when(userRepository.findByEmail("person@example.org"))
                .thenReturn(Optional.of(existing));

        ResponseStatusException unknownEmail = assertThrows(
                ResponseStatusException.class,
                () -> authService.login(new LoginRequest(
                        "missing@example.org", newPassword())));
        ResponseStatusException wrongPassword = assertThrows(
                ResponseStatusException.class,
                () -> authService.login(new LoginRequest(
                        "person@example.org", newPassword())));

        assertEquals(HttpStatus.UNAUTHORIZED.value(), unknownEmail.getStatusCode().value());
        assertEquals(unknownEmail.getReason(), wrongPassword.getReason());
        verify(jwtService, never()).createAccessToken(any(User.class));
    }

    @Test
    void disabledUserCannotLogin() {
        User existing = user("disabled@example.org", UserRole.DONOR);
        String password = newPassword();
        existing.setPasswordHash(passwordEncoder.encode(password));
        existing.setEnabled(false);
        when(userRepository.findByEmail("disabled@example.org"))
                .thenReturn(Optional.of(existing));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> authService.login(new LoginRequest(
                        "disabled@example.org", password)));

        assertEquals(HttpStatus.UNAUTHORIZED.value(), exception.getStatusCode().value());
        verify(jwtService, never()).createAccessToken(any(User.class));
    }

    private static User user(String email, UserRole role) {
        User user = new User();
        user.setUserId(UUID.randomUUID().toString());
        user.setFullName("Test User");
        user.setEmail(email);
        user.setPhone("+14155550123");
        user.setRole(role);
        user.setEnabled(true);
        return user;
    }

    static String newPassword() {
        return "Aa1!" + UUID.randomUUID().toString().replace("-", "x");
    }
}
