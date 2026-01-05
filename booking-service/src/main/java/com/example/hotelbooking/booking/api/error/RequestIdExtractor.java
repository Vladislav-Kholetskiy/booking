package com.example.hotelbooking.booking.api.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;

public final class RequestIdExtractor {

    private static final String HEADER = "X-Request-Id";

    private RequestIdExtractor() {
    }

    public static String getOrNa(HttpServletRequest request) {
        String fromMdc = MDC.get("requestId");
        if (fromMdc != null && !fromMdc.isBlank()) {
            return fromMdc;
        }
        if (request == null) return "N/A";
        String rid = request.getHeader(HEADER);
        return (rid == null || rid.isBlank()) ? "N/A" : rid;
    }
}
