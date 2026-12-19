package com.warmconnect.config;

import com.warmconnect.dto.RegisterRequest;
import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.UserRepository;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Component
@ConditionalOnProperty(
        name = "security.bootstrap-admin.enabled",
        havingValue = "true")
public class BootstrapAdminRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;
    private final String fullName;
    private final String email;
    private final String phone;
    private final String password;

    public BootstrapAdminRunner(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            Validator validator,
            @Value("${security.bootstrap-admin.full-name:}") String fullName,
            @Value("${security.bootstrap-admin.email:}") String email,
            @Value("${security.bootstrap-admin.phone:}") String phone,
            @Value("${security.bootstrap-admin.password:}") String password) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.validator = validator;
        this.fullName = fullName;
        this.email = email;
        this.phone = phone;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        RegisterRequest bootstrapRequest = new RegisterRequest(
                fullName,
                email,
                phone,
                password,
                UserRole.ADMIN);
        if (!validator.validate(bootstrapRequest).isEmpty()) {
            throw new IllegalStateException(
                    "Bootstrap admin configuration is incomplete or invalid");
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        User existing = userRepository.findByEmail(normalizedEmail).orElse(null);
        if (existing != null) {
            if (existing.getRole() != UserRole.ADMIN || !existing.isEnabled()) {
                throw new IllegalStateException(
                        "Bootstrap admin email is already used by an account "
                                + "that cannot be bootstrapped");
            }
            return;
        }

        User admin = new User();
        admin.setUserId(UUID.randomUUID().toString());
        admin.setFullName(fullName.trim());
        admin.setEmail(normalizedEmail);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setPhone(phone);
        admin.setRole(UserRole.ADMIN);
        admin.setEnabled(true);
        admin.setCreatedAt(Instant.now());
        try {
            userRepository.save(admin);
        } catch (DuplicateEmailException exception) {
            User racedUser = userRepository.findByEmail(normalizedEmail)
                    .orElseThrow(() -> new IllegalStateException(
                            "Bootstrap admin could not be created"));
            if (racedUser.getRole() != UserRole.ADMIN || !racedUser.isEnabled()) {
                throw new IllegalStateException(
                        "Bootstrap admin email is already used by an account "
                                + "that cannot be bootstrapped");
            }
        }
    }
}
