package com.warmconnect;

import org.springframework.test.context.DynamicPropertyRegistry;

import java.security.SecureRandom;
import java.util.Base64;

public final class TestJwtKey {

    private static final String SIGNING_KEY = createSigningKey();

    private TestJwtKey() {
    }

    public static void register(DynamicPropertyRegistry registry) {
        registry.add("security.jwt.signing-key-base64", () -> SIGNING_KEY);
    }

    private static String createSigningKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}
