package com.warmconnect.repository;

import com.warmconnect.model.User;

import java.util.Optional;

public interface UserRepository {

    User save(User user);

    Optional<User> findById(String userId);

    Optional<User> findByEmail(String email);
}
