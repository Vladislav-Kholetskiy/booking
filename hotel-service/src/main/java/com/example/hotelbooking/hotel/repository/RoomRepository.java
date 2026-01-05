package com.example.hotelbooking.hotel.repository;

import com.example.hotelbooking.hotel.entity.Room;
import com.example.hotelbooking.hotel.entity.RoomHoldStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RoomRepository extends JpaRepository<Room, Long> {

    List<Room> findByHotelId(Long hotelId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Room r where r.id = :id")
    Optional<Room> findByIdForUpdate(@Param("id") Long id);

    /**
     * Свободные комнаты на период [startDate, endDate) с учетом HOLD/COMMITTED.
     * Пересечение: hold.start < end AND hold.end > start
     */
    @Query("""
        select r
        from Room r
        where r.available = true
          and not exists (
              select 1
              from RoomHold h
              where h.roomId = r.id
                and h.status in :busyStatuses
                and h.startDate < :endDate
                and h.endDate > :startDate
          )
        order by r.id asc
        """)
    List<Room> findFreeRooms(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("busyStatuses") Collection<RoomHoldStatus> busyStatuses
    );

    /**
     * Рекомендованные свободные комнаты: сортировка по timesBooked asc, затем id asc.
     */
    @Query("""
        select r
        from Room r
        where r.available = true
          and not exists (
              select 1
              from RoomHold h
              where h.roomId = r.id
                and h.status in :busyStatuses
                and h.startDate < :endDate
                and h.endDate > :startDate
          )
        order by r.timesBooked asc, r.id asc
        """)
    List<Room> findFreeRoomsRecommended(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("busyStatuses") Collection<RoomHoldStatus> busyStatuses
    );
}
