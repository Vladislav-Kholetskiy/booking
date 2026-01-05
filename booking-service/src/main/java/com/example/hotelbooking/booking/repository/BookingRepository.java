package com.example.hotelbooking.booking.repository;

import com.example.hotelbooking.booking.entity.Booking;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    Optional<Booking> findByRequestId(String requestId);

    List<Booking> findAllByUserId(Long userId);
}
