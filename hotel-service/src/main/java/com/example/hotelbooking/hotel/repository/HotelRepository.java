package com.example.hotelbooking.hotel.repository;

import com.example.hotelbooking.hotel.entity.Hotel;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HotelRepository extends JpaRepository<Hotel, Long> {
}
