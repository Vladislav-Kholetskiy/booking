package com.example.hotelbooking.hotel.api.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;

public final class RequestIdExtractor {

    private static final String HEADER = "X-Request-Id";
    private static final String MDC_KEY = "requestId";

    private RequestIdExtractor() {}

    public static String getOrNa(HttpServletRequest request) {
        String fromMdc = MDC.get(MDC_KEY);
        if (fromMdc != null && !fromMdc.isBlank()) {
            return fromMdc;
        }
        if (request == null) return "n/a";
        String rid = request.getHeader(HEADER);
        return (rid == null || rid.isBlank()) ? "n/a" : rid;
    }
}
