package com.example.hotelbooking.hotel.api.controller;

import com.example.hotelbooking.hotel.api.dto.CreateHotelRequest;
import com.example.hotelbooking.hotel.api.dto.HotelResponse;
import com.example.hotelbooking.hotel.api.dto.UpdateHotelRequest;
import com.example.hotelbooking.hotel.service.HotelService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/hotels")
@RequiredArgsConstructor
public class HotelController {

    private final HotelService hotelService;

    // ADMIN
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public HotelResponse createHotel(@Valid @RequestBody CreateHotelRequest request) {
        return hotelService.createHotel(request);
    }

    // USER/ADMIN
    @GetMapping
    @PreAuthorize("hasAnyRole('USER','ADMIN')")
    public List<HotelResponse> getAllHotels() {
        return hotelService.getAllHotels();
    }

    // USER/ADMIN
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('USER','ADMIN')")
    public HotelResponse getHotel(@PathVariable Long id) {
        return hotelService.getHotel(id);
    }

    // ADMIN
    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public HotelResponse updateHotel(
            @PathVariable Long id,
            @Valid @RequestBody UpdateHotelRequest request
    ) {
        return hotelService.updateHotel(id, request);
    }

    // ADMIN
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deleteHotel(@PathVariable Long id) {
        hotelService.deleteHotel(id);
    }
}
