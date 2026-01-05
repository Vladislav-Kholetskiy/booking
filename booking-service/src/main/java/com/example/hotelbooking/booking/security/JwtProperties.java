package com.example.hotelbooking.booking.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "security.jwt")
public record JwtProperties(
        String issuer,
        long ttlSeconds,
        String secretBase64
) {}
