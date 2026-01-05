package com.example.hotelbooking.hotel.service;

import com.example.hotelbooking.hotel.internal.dto.ConfirmAvailabilityRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class RoomAvailabilityValidator {

    public void requireRequestId(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-Request-Id header is required");
        }
    }

    public void validateDates(ConfirmAvailabilityRequest request) {
        if (request == null || request.startDate() == null || request.endDate() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startDate/endDate are required");
        }
        if (!request.startDate().isBefore(request.endDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startDate must be before endDate");
        }
    }
}
