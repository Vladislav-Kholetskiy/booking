package com.example.hotelbooking.booking.service;

import com.example.hotelbooking.booking.api.dto.BookingResponse;
import com.example.hotelbooking.booking.api.dto.CreateBookingRequest;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

public interface BookingService {

    BookingResponse createBooking(CreateBookingRequest request, String requestId, Jwt jwt);

    BookingResponse getById(long id, Jwt jwt);

    List<BookingResponse> list(Long userId, Jwt jwt);

    BookingResponse cancel(long id, String requestId, Jwt jwt);
}
