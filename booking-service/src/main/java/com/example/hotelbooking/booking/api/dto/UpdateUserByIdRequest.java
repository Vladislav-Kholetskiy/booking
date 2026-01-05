package com.example.hotelbooking.booking.api.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateUserByIdRequest(
        @NotNull Long id,
        String username,
        String password,
        String role
) {}
