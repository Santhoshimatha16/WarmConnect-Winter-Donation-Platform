package com.warmconnect.repository;

import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InMemoryUserRepositoryTest {

    @Test
    void lookupByIdAndNormalizedEmailReturnsSavedUser() {
        InMemoryUserRepository repository = new InMemoryUserRepository();
        User user = user(" Person@Example.org ");

        repository.save(user);

        assertEquals(user, repository.findById(user.getUserId()).orElseThrow());
        assertEquals(user, repository.findByEmail("person@example.org").orElseThrow());
        assertEquals("person@example.org", user.getEmail());
    }

    @Test
    void emailUniquenessIsCaseInsensitive() {
        InMemoryUserRepository repository = new InMemoryUserRepository();
        repository.save(user("person@example.org"));

        assertThrows(DuplicateEmailException.class,
                () -> repository.save(user("PERSON@example.org")));
    }

    private static User user(String email) {
        User user = new User();
        user.setUserId(UUID.randomUUID().toString());
        user.setFullName("Test Person");
        user.setEmail(email);
        user.setPasswordHash("encoded");
        user.setPhone("+14155550123");
        user.setRole(UserRole.DONOR);
        user.setEnabled(true);
        return user;
    }
}
