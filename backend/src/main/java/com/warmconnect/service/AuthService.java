package com.warmconnect.service;

import com.warmconnect.dto.AuthResponse;
import com.warmconnect.dto.LoginRequest;
import com.warmconnect.dto.RegisterRequest;
import com.warmconnect.dto.UserIdentityResponse;
import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.exception.InvalidCredentialsException;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.UserRepository;
import com.warmconnect.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final String timingDummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        byte[] randomBytes = new byte[32];
        SECURE_RANDOM.nextBytes(randomBytes);
        this.timingDummyPasswordHash = passwordEncoder.encode(
                Base64.getEncoder().encodeToString(randomBytes));
    }

    public UserIdentityResponse register(RegisterRequest request) {
        if (request.role() != UserRole.DONOR
                && request.role() != UserRole.BENEFICIARY) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Public registration is limited to donor and beneficiary accounts");
        }

        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.findByEmail(normalizedEmail).isPresent()) {
            throw new DuplicateEmailException();
        }

        User user = new User();
        user.setUserId(UUID.randomUUID().toString());
        user.setFullName(request.fullName().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setPhone(request.phone());
        user.setRole(request.role());
        user.setEnabled(true);
        user.setCreatedAt(Instant.now());

        User savedUser = userRepository.save(user);
        return identity(savedUser);
    }

    public AuthResponse login(LoginRequest request) {
        Optional<User> candidate = userRepository.findByEmail(
                normalizeEmail(request.email()));
        if (candidate.isEmpty()) {
            passwordEncoder.matches(request.password(), timingDummyPasswordHash);
            throw invalidCredentials();
        }

        User user = candidate.orElseThrow();
        boolean passwordMatches = passwordEncoder.matches(
                request.password(),
                user.getPasswordHash());
        if (!passwordMatches || !user.isEnabled()) {
            throw invalidCredentials();
        }
        return jwtService.createAccessToken(user);
    }

    public UserIdentityResponse identity(User user) {
        return new UserIdentityResponse(user.getUserId(), user.getEmail(), user.getRole());
    }

    private static ResponseStatusException invalidCredentials() {
        return new InvalidCredentialsException();
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
