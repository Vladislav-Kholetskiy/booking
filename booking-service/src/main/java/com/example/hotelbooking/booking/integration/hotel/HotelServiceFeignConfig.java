package com.example.hotelbooking.booking.integration.hotel;

import com.example.hotelbooking.booking.security.JwtService;
import feign.Logger;
import feign.RequestInterceptor;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.URI;
import java.util.UUID;

public class HotelServiceFeignConfig {

    private static final String REQUEST_ID_HEADER = "X-Request-Id";
    private static final String REQUEST_ID_MDC_KEY = "requestId";
    private static final String AUTH_HEADER = "Authorization";

    private static final String INTERNAL_PREFIX = "/api/rooms/";
    private static final String INTERNAL_CONFIRM_SUFFIX = "/confirm-availability";
    private static final String INTERNAL_COMMIT_SUFFIX = "/commit";
    private static final String INTERNAL_RELEASE_SUFFIX = "/release";

    @Bean
    Logger.Level feignLoggerLevel() {
        return Logger.Level.BASIC;
    }

    @Bean
    RequestInterceptor propagateHeadersInterceptor(JwtService jwtService) {
        return template -> {

            // -------------------------
            // 1) X-Request-Id
            // -------------------------
            String requestId = MDC.get(REQUEST_ID_MDC_KEY);

            if (!StringUtils.hasText(requestId)) {
                var attrs = RequestContextHolder.getRequestAttributes();
                if (attrs instanceof ServletRequestAttributes sra) {
                    requestId = sra.getRequest().getHeader(REQUEST_ID_HEADER);
                }
            }

            if (!StringUtils.hasText(requestId)) {
                requestId = UUID.randomUUID().toString();
            }

            MDC.put(REQUEST_ID_MDC_KEY, requestId);
            template.header(REQUEST_ID_HEADER, requestId);

            // -------------------------
            // 2) Authorization
            // -------------------------
            // Важно: template.path() стабильнее, чем template.url()
            // url может быть полным (http://host/...), а path всегда начинается с "/"
            String path = extractPath(template);

            if (isInternalPath(path)) {
                String serviceJwt = jwtService.generateServiceToken("booking-service");
                template.header(AUTH_HEADER, "Bearer " + serviceJwt);
                return;
            }

            // public calls: forward user's JWT if present
            String auth = null;
            var attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes sra) {
                auth = sra.getRequest().getHeader(AUTH_HEADER);
            }
            if (StringUtils.hasText(auth)) {
                template.header(AUTH_HEADER, auth);
            }
        };
    }

    /**
     * Возвращает path вида "/api/rooms/1/commit".
     * Если Feign вернул полный url, аккуратно парсим.
     */
    private String extractPath(feign.RequestTemplate template) {
        // В большинстве случаев это уже "/api/..."
        String path = template.path();
        if (StringUtils.hasText(path)) return path;

        // Фоллбек: url может быть "/api/..." или "http://.../api/..."
        String url = template.url();
        if (!StringUtils.hasText(url)) return "";

        try {
            if (url.startsWith("http://") || url.startsWith("https://")) {
                return URI.create(url).getPath();
            }
            // если это относительный url
            int q = url.indexOf('?');
            return (q >= 0) ? url.substring(0, q) : url;
        } catch (Exception ignored) {
            return url;
        }
    }

    private boolean isInternalPath(String path) {
        if (!StringUtils.hasText(path)) return false;
        if (!path.startsWith(INTERNAL_PREFIX)) return false;

        return path.endsWith(INTERNAL_CONFIRM_SUFFIX)
                || path.endsWith(INTERNAL_COMMIT_SUFFIX)
                || path.endsWith(INTERNAL_RELEASE_SUFFIX);
    }
}
