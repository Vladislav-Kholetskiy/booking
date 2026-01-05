package com.example.hotelbooking.booking.api.dto;

import java.time.Instant;
import java.time.LocalDate;

public record BookingResponse(
        Long id,
        String requestId,
        Long userId,
        Long roomId,
        LocalDate startDate,
        LocalDate endDate,
        String status,
        Instant createdAt
) {}
