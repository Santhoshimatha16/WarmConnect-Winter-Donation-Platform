package com.warmconnect.config;

import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import com.warmconnect.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BootstrapAdminRunnerTest {

    private UserRepository userRepository;
    private BCryptPasswordEncoder passwordEncoder;
    private LocalValidatorFactoryBean validator;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
    }

    @AfterEach
    void tearDown() {
        validator.close();
    }

    @Test
    void createsAnAdminWithBcryptHashAndDoesNotSavePlaintext() {
        when(userRepository.findByEmail("admin@example.org"))
                .thenReturn(Optional.empty());
        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        String password = "Strong!AdminPassword123";

        runner(password).run(new DefaultApplicationArguments(new String[0]));

        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User created = captor.getValue();
        assertEquals(UserRole.ADMIN, created.getRole());
        assertEquals("admin@example.org", created.getEmail());
        assertFalse(password.equals(created.getPasswordHash()));
        assertTrue(passwordEncoder.matches(password, created.getPasswordHash()));
    }

    @Test
    void existingAdminIsNotOverwrittenOnRestart() {
        User existing = new User();
        existing.setRole(UserRole.ADMIN);
        existing.setEnabled(true);
        when(userRepository.findByEmail("admin@example.org"))
                .thenReturn(Optional.of(existing));

        runner("Strong!AdminPassword123")
                .run(new DefaultApplicationArguments(new String[0]));

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void incompleteBootstrapConfigurationFailsBeforeWriting() {
        assertThrows(IllegalStateException.class, () -> new BootstrapAdminRunner(
                userRepository,
                passwordEncoder,
                validator,
                "Bootstrap Admin",
                "not-an-email",
                "+14155550123",
                "weak").run(new DefaultApplicationArguments(new String[0])));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void concurrentDuplicateEmailIsAcceptedOnlyWhenExistingAccountIsAdmin() {
        User admin = new User();
        admin.setRole(UserRole.ADMIN);
        admin.setEnabled(true);
        when(userRepository.findByEmail("admin@example.org"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(admin));
        when(userRepository.save(any(User.class))).thenThrow(new DuplicateEmailException());

        runner("Strong!AdminPassword123")
                .run(new DefaultApplicationArguments(new String[0]));

        verify(userRepository).save(any(User.class));
    }

    private BootstrapAdminRunner runner(String password) {
        return new BootstrapAdminRunner(
                userRepository,
                passwordEncoder,
                validator,
                "Bootstrap Admin",
                "admin@example.org",
                "+14155550123",
                password);
    }
}
