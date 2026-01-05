package com.example.hotelbooking.booking.security;

import com.example.hotelbooking.booking.entity.Role;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class JwtService {

    private final JwtEncoder encoder;
    private final JwtProperties props;

    public JwtService(JwtEncoder encoder, JwtProperties props) {
        this.encoder = encoder;
        this.props = props;
    }

    /** USER/ADMIN token (contains uid) */
    public String generateUserToken(long userId, String username, Role role) {
        if (role == null) role = Role.USER;

        Instant now = Instant.now();
        Instant exp = now.plusSeconds(props.ttlSeconds());

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.issuer())
                .issuedAt(now)
                .expiresAt(exp)
                .subject(username)
                .claim("uid", userId)
                .claim("role", role.name())
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** SERVICE token (no uid) for service-to-service calls */
    public String generateServiceToken(String serviceSubject) {
        String sub = (serviceSubject == null || serviceSubject.isBlank()) ? "booking-service" : serviceSubject;

        Instant now = Instant.now();
        Instant exp = now.plusSeconds(props.ttlSeconds());

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.issuer())
                .issuedAt(now)
                .expiresAt(exp)
                .subject(sub)
                .claim("role", Role.SERVICE.name())
                .claim("svc", true)
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long getTtlSeconds() {
        return props.ttlSeconds();
    }
}
