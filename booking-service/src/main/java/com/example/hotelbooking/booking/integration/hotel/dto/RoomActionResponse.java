package com.example.hotelbooking.booking.integration.hotel.dto;

public record RoomActionResponse(
        Long roomId,
        String requestId,
        String result
) {
}
