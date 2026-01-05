package com.example.hotelbooking.booking.api.dto;

import com.example.hotelbooking.booking.entity.Role;
import com.example.hotelbooking.booking.entity.User;

public record UserResponse(
        Long id,
        String username,
        Role role
) {
    public static UserResponse from(User u) {
        if (u == null) return null;
        return new UserResponse(u.getId(), u.getUsername(), u.getRole());
    }
}
