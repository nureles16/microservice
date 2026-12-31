package com.examplatform.auth;

import java.util.UUID;

public record UserResponse(UUID id, String email, String fullName, Role role) {

    static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }
}
