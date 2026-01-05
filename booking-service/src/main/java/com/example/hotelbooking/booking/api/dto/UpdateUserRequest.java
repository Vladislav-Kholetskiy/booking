package com.example.hotelbooking.booking.api.dto;

import com.example.hotelbooking.booking.entity.Role;
import jakarta.validation.constraints.Size;

public record UpdateUserRequest(
        @Size(min = 1, max = 255) String username,
        @Size(min = 1, max = 255) String password,
        Role role
) {
}
