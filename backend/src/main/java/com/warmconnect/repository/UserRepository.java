package com.warmconnect.repository;

import com.warmconnect.model.User;
import com.warmconnect.model.UserRole;

import java.util.List;
import java.util.Optional;

public interface UserRepository {

    User save(User user);

    Optional<User> findById(String userId);

    Optional<User> findByEmail(String email);

    List<String> findEnabledUserIdsByRole(UserRole role);
}
