package com.example.hotelbooking.hotel.internal.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record ConfirmAvailabilityRequest(
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate
) {
}
