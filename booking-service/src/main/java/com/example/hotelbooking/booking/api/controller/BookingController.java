package com.example.hotelbooking.booking.api.controller;

import com.example.hotelbooking.booking.api.dto.BookingResponse;
import com.example.hotelbooking.booking.api.dto.CreateBookingRequest;
import com.example.hotelbooking.booking.service.BookingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse create(
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @Valid @RequestBody CreateBookingRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return bookingService.createBooking(request, requestId, jwt);
    }

    /**
     * ✅ ТЗ: список бронирований
     * USER  -> только свои
     * ADMIN -> все/по userId (если передали)
     */
    @GetMapping
    public List<BookingResponse> list(
            @RequestParam(value = "userId", required = false) Long userId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return bookingService.list(userId, jwt);
    }

    @GetMapping("/{id}")
    public BookingResponse getById(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return bookingService.getById(id, jwt);
    }

    @DeleteMapping("/{id}")
    public BookingResponse cancel(
            @PathVariable long id,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return bookingService.cancel(id, requestId, jwt);
    }
}
