package com.example.hotelbooking.hotel.repository;

import com.example.hotelbooking.hotel.entity.RoomHold;
import com.example.hotelbooking.hotel.entity.RoomHoldStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

public interface RoomHoldRepository extends JpaRepository<RoomHold, Long> {

    Optional<RoomHold> findByRoomIdAndRequestId(Long roomId, String requestId);

    boolean existsByRoomIdAndStatusInAndRequestIdNotAndStartDateLessThanAndEndDateGreaterThan(
            Long roomId,
            Collection<RoomHoldStatus> statuses,
            String requestId,
            LocalDate endDate,   // request.endDate
            LocalDate startDate  // request.startDate
    );
}
