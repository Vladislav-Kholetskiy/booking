package com.example.hotelbooking.booking.integration.hotel.dto;

public record ConfirmAvailabilityResponse(
        Long roomId,
        String requestId,
        String result
) {
}
