package com.warmconnect.dto;

import com.warmconnect.model.UserRole;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.nio.charset.StandardCharsets;

public record RegisterRequest(
        @NotBlank
        @Size(max = 100)
        String fullName,

        @NotBlank
        @Email
        @Size(max = 254)
        String email,

        @NotBlank
        @Pattern(regexp = "^\\+?[1-9][0-9]{7,14}$")
        String phone,

        @NotBlank
        @Size(min = 12, max = 72)
        String password,

        @NotNull
        UserRole role) {

    @AssertTrue(message = "Password must contain uppercase, lowercase, numeric and special characters")
    public boolean isPasswordStrong() {
        if (password == null
                || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return false;
        }

        boolean hasUppercase = password.chars().anyMatch(Character::isUpperCase);
        boolean hasLowercase = password.chars().anyMatch(Character::isLowerCase);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        boolean hasSpecial = password.chars().anyMatch(character ->
                !Character.isLetterOrDigit(character));
        return hasUppercase && hasLowercase && hasDigit && hasSpecial;
    }
}
