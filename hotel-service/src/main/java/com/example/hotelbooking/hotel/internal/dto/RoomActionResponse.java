package com.example.hotelbooking.hotel.internal.dto;

public record RoomActionResponse(
        Long roomId,
        String requestId,
        String result
) {
}
