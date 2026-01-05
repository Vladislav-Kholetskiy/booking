package com.example.hotelbooking.hotel.api.controller;

import com.example.hotelbooking.hotel.api.dto.CreateRoomRequest;
import com.example.hotelbooking.hotel.api.dto.RoomResponse;
import com.example.hotelbooking.hotel.api.dto.UpdateRoomRequest;
import com.example.hotelbooking.hotel.internal.dto.ConfirmAvailabilityRequest;
import com.example.hotelbooking.hotel.internal.dto.RoomActionResponse;
import com.example.hotelbooking.hotel.service.RoomAvailabilityService;
import com.example.hotelbooking.hotel.service.RoomService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;
    private final RoomAvailabilityService roomAvailabilityService;

    // ADMIN
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public RoomResponse createRoom(@Valid @RequestBody CreateRoomRequest request) {
        return roomService.createRoom(request);
    }

    /** PUBLIC (USER/ADMIN): список свободных номеров на даты (ТЗ). */
    @GetMapping
    @PreAuthorize("hasAnyRole('USER','ADMIN')")
    public List<RoomResponse> getFreeRooms(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return roomService.getFreeRooms(startDate, endDate);
    }

    /** PUBLIC (USER/ADMIN): рекомендованные свободные номера (ТЗ) — timesBooked asc, id asc. */
    @GetMapping("/recommend")
    @PreAuthorize("hasAnyRole('USER','ADMIN')")
    public List<RoomResponse> recommendRooms(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return roomService.recommendRooms(startDate, endDate);
    }

    // USER/ADMIN
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('USER','ADMIN')")
    public RoomResponse getRoom(@PathVariable Long id) {
        return roomService.getRoom(id);
    }

    // ADMIN
    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public RoomResponse updateRoom(
            @PathVariable Long id,
            @Valid @RequestBody UpdateRoomRequest request
    ) {
        return roomService.updateRoom(id, request);
    }


    // ADMIN
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deleteRoom(@PathVariable Long id) {
        roomService.deleteRoom(id);
    }

    /** STATS: загруженность (timesBooked). */
    @GetMapping("/stats")
    @PreAuthorize("hasRole('ADMIN')")
    public List<RoomResponse> stats(@RequestParam(required = false) Long hotelId) {
        return roomService.getRoomStats(hotelId);
    }

    /** INTERNAL: confirm-availability => создаёт HOLD (HELD) */
    @PostMapping("/{id}/confirm-availability")
    @PreAuthorize("hasRole('SERVICE')")
    public RoomActionResponse confirmAvailability(
            @PathVariable("id") Long roomId,
            @RequestHeader("X-Request-Id") String requestId,
            @Valid @RequestBody ConfirmAvailabilityRequest request
    ) {
        return roomAvailabilityService.confirmAvailability(roomId, requestId, request);
    }

    /** INTERNAL: commit => HELD -> COMMITTED + timesBooked++ */
    @PostMapping("/{id}/commit")
    @PreAuthorize("hasRole('SERVICE')")
    public RoomActionResponse commit(
            @PathVariable("id") Long roomId,
            @RequestHeader("X-Request-Id") String requestId
    ) {
        return roomAvailabilityService.commit(roomId, requestId);
    }

    /** INTERNAL: release => HELD -> RELEASED (COMMITTED не трогаем) */
    @PostMapping("/{id}/release")
    @ResponseStatus(HttpStatus.OK)
    @PreAuthorize("hasRole('SERVICE')")
    public void release(
            @PathVariable("id") Long roomId,
            @RequestHeader("X-Request-Id") String requestId
    ) {
        roomAvailabilityService.release(roomId, requestId);
    }
}
