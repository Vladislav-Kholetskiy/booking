package com.example.hotelbooking.hotel.api.dto;

import jakarta.validation.constraints.Size;

public record UpdateRoomRequest(
        @Size(min = 1, max = 255) String number,
        Boolean available
) {
}
