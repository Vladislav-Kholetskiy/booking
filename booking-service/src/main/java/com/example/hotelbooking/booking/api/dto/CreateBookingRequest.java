package com.example.hotelbooking.booking.api.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record CreateBookingRequest(
        Long roomId,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        Boolean autoSelect
) {}
