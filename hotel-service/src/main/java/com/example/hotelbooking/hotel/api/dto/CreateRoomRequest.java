package com.example.hotelbooking.hotel.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateRoomRequest(
        @NotNull Long hotelId,
        @NotBlank String number
) {
}
