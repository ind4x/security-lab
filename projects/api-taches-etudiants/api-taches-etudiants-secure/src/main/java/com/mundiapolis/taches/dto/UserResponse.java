package com.mundiapolis.taches.dto;

import com.mundiapolis.taches.model.User;

public record UserResponse(
        Long id,
        String username,
        String email,
        String role
) {
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getRole());
    }
}
