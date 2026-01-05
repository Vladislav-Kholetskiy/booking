package com.example.hotelbooking.hotel.service;

import com.example.hotelbooking.hotel.api.dto.CreateHotelRequest;
import com.example.hotelbooking.hotel.api.dto.HotelResponse;
import com.example.hotelbooking.hotel.api.dto.UpdateHotelRequest;
import com.example.hotelbooking.hotel.entity.Hotel;
import com.example.hotelbooking.hotel.repository.HotelRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class HotelService {

    private final HotelRepository hotelRepository;

    @Transactional
    public HotelResponse createHotel(CreateHotelRequest request) {
        Hotel hotel = Hotel.builder()
                .name(request.name())
                .address(request.address())
                .build();

        Hotel saved = hotelRepository.save(hotel);
        return new HotelResponse(saved.getId(), saved.getName(), saved.getAddress());
    }

    @Transactional(readOnly = true)
    public List<HotelResponse> getAllHotels() {
        return hotelRepository.findAll()
                .stream()
                .map(h -> new HotelResponse(h.getId(), h.getName(), h.getAddress()))
                .toList();
    }

    @Transactional(readOnly = true)
    public HotelResponse getHotel(Long id) {
        Hotel h = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
        return new HotelResponse(h.getId(), h.getName(), h.getAddress());
    }

    @Transactional
    public HotelResponse updateHotel(Long id, UpdateHotelRequest request) {
        Hotel h = hotelRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));

        if (request != null) {
            if (StringUtils.hasText(request.name())) {
                h.setName(request.name());
            }
            if (StringUtils.hasText(request.address())) {
                h.setAddress(request.address());
            }
        }

        Hotel saved = hotelRepository.save(h);
        return new HotelResponse(saved.getId(), saved.getName(), saved.getAddress());
    }

    @Transactional
    public void deleteHotel(Long id) {
        if (!hotelRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found");
        }
        hotelRepository.deleteById(id);
    }
}
