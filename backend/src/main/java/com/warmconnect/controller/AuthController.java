package com.warmconnect.controller;

import com.warmconnect.dto.AuthResponse;
import com.warmconnect.dto.LoginRequest;
import com.warmconnect.dto.RegisterRequest;
import com.warmconnect.dto.UserIdentityResponse;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<UserIdentityResponse> register(
            @Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserIdentityResponse> currentUser(
            @AuthenticationPrincipal Jwt jwt) {
        String userId = jwt.getClaimAsString("userId");
        String email = jwt.getClaimAsString("email");
        UserRole role;
        try {
            role = UserRole.valueOf(jwt.getClaimAsString("role"));
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid access token");
        }
        if (userId == null || userId.isBlank()
                || !userId.equals(jwt.getSubject())
                || email == null || email.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid access token");
        }
        User identity = new User();
        identity.setUserId(userId);
        identity.setEmail(email);
        identity.setRole(role);
        return ResponseEntity.ok(authService.identity(identity));
    }
}
