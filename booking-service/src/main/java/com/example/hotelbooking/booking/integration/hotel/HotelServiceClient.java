package com.example.hotelbooking.booking.integration.hotel;

import com.example.hotelbooking.booking.integration.hotel.dto.ConfirmAvailabilityRequest;
import com.example.hotelbooking.booking.integration.hotel.dto.RoomActionResponse;
import com.example.hotelbooking.booking.integration.hotel.dto.RoomResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@FeignClient(
        name = "hotel-service",
        configuration = HotelServiceFeignConfig.class
)
public interface HotelServiceClient {

    @GetMapping("/api/rooms/recommend")
    List<RoomResponse> recommendRooms(
            @RequestParam("startDate")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,

            @RequestParam("endDate")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    );

    @PostMapping("/api/rooms/{id}/confirm-availability")
    RoomActionResponse confirmAvailability(
            @PathVariable("id") Long roomId,
            @RequestHeader("X-Request-Id") String requestId,
            @RequestBody ConfirmAvailabilityRequest request
    );

    @PostMapping("/api/rooms/{id}/commit")
    RoomActionResponse commit(
            @PathVariable("id") Long roomId,
            @RequestHeader("X-Request-Id") String requestId
    );

    @PostMapping("/api/rooms/{id}/release")
    void release(
            @PathVariable("id") Long roomId,
            @RequestHeader("X-Request-Id") String requestId
    );
}
