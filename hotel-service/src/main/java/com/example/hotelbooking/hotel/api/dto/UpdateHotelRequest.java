package com.example.hotelbooking.hotel.api.dto;

import jakarta.validation.constraints.Size;

public record UpdateHotelRequest(
        @Size(min = 1, max = 255) String name,
        @Size(min = 1, max = 255) String address
) {
}
