package com.example.hotelbooking.booking.integration.hotel.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record ConfirmAvailabilityRequest(
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate
) {
}
