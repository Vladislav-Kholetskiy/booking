package com.example.hotelbooking.hotel.api.error;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        Instant timestamp,
        String path,
        int status,
        String error,
        String requestId,
        String message,
        Map<String, Object> details
) {
}
