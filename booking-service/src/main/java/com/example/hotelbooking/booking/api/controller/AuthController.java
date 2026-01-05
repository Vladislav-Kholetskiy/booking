package com.example.hotelbooking.booking.api.controller;

import com.example.hotelbooking.booking.api.dto.AuthRequest;
import com.example.hotelbooking.booking.api.dto.AuthResponse;
import com.example.hotelbooking.booking.security.JwtService;
import com.example.hotelbooking.booking.service.UserAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class AuthController {

    private final UserAuthService userAuthService;
    private final JwtService jwtService;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody AuthRequest request) {
        String token = userAuthService.register(request.username(), request.password());
        return new AuthResponse(token, "Bearer", jwtService.getTtlSeconds());
    }

    @PostMapping("/auth")
    public AuthResponse auth(@Valid @RequestBody AuthRequest request) {
        String token = userAuthService.auth(request.username(), request.password());
        return new AuthResponse(token, "Bearer", jwtService.getTtlSeconds());
    }
}
