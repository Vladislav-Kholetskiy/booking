package com.example.hotelbooking.booking.api.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PingController {

    @GetMapping("/api/bookings/ping")
    public String ping() {
        return "booking-service ok";
    }
}
