package com.warmconnect.security;

import com.warmconnect.config.JwtProperties;
import com.warmconnect.dto.AuthResponse;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.config.JwtConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {

    @Test
    void generatedTokenIsSignedAndContainsRequiredClaimsAndExpiry() {
        JwtProperties properties = new JwtProperties(
                "https://warmconnect.example",
                randomSigningKey(),
                Duration.ofMinutes(15));
        JwtConfiguration configuration = new JwtConfiguration();
        var key = configuration.jwtSigningKey(properties);
        JwtEncoder encoder = configuration.jwtEncoder(key);
        JwtDecoder decoder = configuration.jwtDecoder(key, properties);
        JwtService jwtService = new JwtService(encoder, properties);

        User user = new User();
        user.setUserId("user-123");
        user.setEmail("person@example.org");
        user.setRole(UserRole.DONOR);

        AuthResponse response = jwtService.createAccessToken(user);
        var decoded = decoder.decode(response.accessToken());

        assertEquals("Bearer", response.tokenType());
        assertEquals(900, response.expiresIn());
        assertEquals("https://warmconnect.example", decoded.getIssuer().toString());
        assertEquals("user-123", decoded.getSubject());
        assertEquals("user-123", decoded.getClaimAsString("userId"));
        assertEquals("person@example.org", decoded.getClaimAsString("email"));
        assertEquals("DONOR", decoded.getClaimAsString("role"));
        assertNotNull(decoded.getExpiresAt());
    }

    @Test
    void signingConfigurationRejectsMissingOrWeakSecret() {
        JwtConfiguration configuration = new JwtConfiguration();

        assertThrows(IllegalStateException.class, () ->
                configuration.jwtSigningKey(
                        new JwtProperties(
                                "https://warmconnect.example",
                                "",
                                Duration.ofMinutes(15))));
        assertThrows(IllegalStateException.class, () ->
                configuration.jwtSigningKey(new JwtProperties(
                        "",
                        randomSigningKey(),
                        Duration.ofMinutes(15))));
        assertThrows(IllegalStateException.class, () ->
                configuration.jwtSigningKey(new JwtProperties(
                        "https://warmconnect.example",
                        Base64.getEncoder().encodeToString(new byte[16]),
                        Duration.ofMinutes(15))));
    }

    private static String randomSigningKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}
