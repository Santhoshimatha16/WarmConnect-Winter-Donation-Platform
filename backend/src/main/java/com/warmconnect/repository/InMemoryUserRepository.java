package com.warmconnect.repository;

import com.warmconnect.exception.DuplicateEmailException;
import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.Locale;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
@Profile("local")
public class InMemoryUserRepository implements UserRepository {

    private final ConcurrentHashMap<String, User> usersById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, User> usersByEmail = new ConcurrentHashMap<>();

    @Override
    public synchronized User save(User user) {
        String normalizedEmail = normalizeEmail(user.getEmail());
        if (usersByEmail.containsKey(normalizedEmail)) {
            throw new DuplicateEmailException();
        }
        if (usersById.containsKey(user.getUserId())) {
            throw new IllegalStateException("User ID already exists");
        }

        user.setEmail(normalizedEmail);
        usersById.put(user.getUserId(), user);
        usersByEmail.put(normalizedEmail, user);
        return user;
    }

    @Override
    public Optional<User> findById(String userId) {
        return Optional.ofNullable(usersById.get(userId));
    }

    @Override
    public Optional<User> findByEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(usersByEmail.get(normalizeEmail(email)));
    }

    @Override
    public List<String> findEnabledUserIdsByRole(UserRole role) {
        return usersById.values().stream()
                .filter(User::isEnabled)
                .filter(user -> user.getRole() == role)
                .map(User::getUserId)
                .toList();
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
