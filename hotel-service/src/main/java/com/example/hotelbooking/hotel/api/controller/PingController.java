package com.example.hotelbooking.hotel.api.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PingController {

    @GetMapping("/api/hotels/ping")
    public String ping() {
        return "hotel-service ok";
    }
}
