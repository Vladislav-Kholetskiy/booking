package com.example.hotelbooking.hotel.api.dto;

public record RoomResponse(
        Long id,
        Long hotelId,
        String number,
        boolean available,
        long timesBooked
) {
}
