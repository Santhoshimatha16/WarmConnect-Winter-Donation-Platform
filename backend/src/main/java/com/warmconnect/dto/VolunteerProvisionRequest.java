package com.warmconnect.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.nio.charset.StandardCharsets;
import java.util.List;

public record VolunteerProvisionRequest(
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

        @NotEmpty
        @Size(max = 50)
        List<@NotBlank @Size(max = 100) String> serviceAreas,

        @Min(1)
        @Max(50)
        int maxActiveAssignments) {

    @AssertTrue(message = "Password must contain uppercase, lowercase, numeric and special characters")
    public boolean isPasswordStrong() {
        if (password == null
                || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return false;
        }
        return password.chars().anyMatch(Character::isUpperCase)
                && password.chars().anyMatch(Character::isLowerCase)
                && password.chars().anyMatch(Character::isDigit)
                && password.chars().anyMatch(character ->
                !Character.isLetterOrDigit(character));
    }
}
