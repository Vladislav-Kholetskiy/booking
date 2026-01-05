package com.example.hotelbooking.hotel.service;

import com.example.hotelbooking.hotel.api.dto.CreateRoomRequest;
import com.example.hotelbooking.hotel.api.dto.RoomResponse;
import com.example.hotelbooking.hotel.api.dto.UpdateRoomRequest;
import com.example.hotelbooking.hotel.entity.Hotel;
import com.example.hotelbooking.hotel.entity.Room;
import com.example.hotelbooking.hotel.entity.RoomHoldStatus;
import com.example.hotelbooking.hotel.repository.HotelRepository;
import com.example.hotelbooking.hotel.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RoomService {

    private static final EnumSet<RoomHoldStatus> BUSY_STATUSES = EnumSet.of(RoomHoldStatus.HELD, RoomHoldStatus.COMMITTED);

    private final RoomRepository roomRepository;
    private final HotelRepository hotelRepository;

    @Transactional
    public RoomResponse createRoom(CreateRoomRequest request) {
        Hotel hotel = hotelRepository.findById(request.hotelId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));

        Room room = Room.builder()
                .hotel(hotel)
                .number(request.number())
                .available(true)
                .timesBooked(0)
                .build();

        try {
            Room saved = roomRepository.save(room);
            return toResponse(saved);
        } catch (DataIntegrityViolationException e) {
            // ✅ Явный 409 вместо 500, понятный для клиента
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Room number already exists in this hotel");
        }
    }

    @Transactional(readOnly = true)
    public List<RoomResponse> getFreeRooms(LocalDate startDate, LocalDate endDate) {
        validateDates(startDate, endDate);
        return roomRepository.findFreeRooms(startDate, endDate, BUSY_STATUSES)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RoomResponse> recommendRooms(LocalDate startDate, LocalDate endDate) {
        validateDates(startDate, endDate);
        return roomRepository.findFreeRoomsRecommended(startDate, endDate, BUSY_STATUSES)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public RoomResponse getRoom(Long id) {
        Room room = roomRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
        return toResponse(room);
    }

    @Transactional
    public RoomResponse updateRoom(Long id, UpdateRoomRequest request) {
        Room room = roomRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        if (request != null) {
            if (StringUtils.hasText(request.number())) {
                room.setNumber(request.number());
            }
            if (request.available() != null) {
                room.setAvailable(request.available());
            }
        }

        try {
            Room saved = roomRepository.save(room);
            return toResponse(saved);
        } catch (DataIntegrityViolationException e) {
            // если обновлением сделали дубликат номера в том же отеле
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Room number already exists in this hotel");
        }
    }

    @Transactional
    public void deleteRoom(Long id) {
        if (!roomRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found");
        }
        roomRepository.deleteById(id);
    }

    @Transactional(readOnly = true)
    public List<RoomResponse> getRoomStats(Long hotelId) {
        List<Room> rooms;
        if (hotelId != null) {
            rooms = roomRepository.findByHotelId(hotelId);
        } else {
            rooms = roomRepository.findAll();
        }

        return rooms.stream()
                .sorted(Comparator.comparingLong(Room::getTimesBooked).reversed()
                        .thenComparing(Room::getId))
                .map(this::toResponse)
                .toList();
    }

    private RoomResponse toResponse(Room room) {
        Long hotelId = room.getHotel() != null ? room.getHotel().getId() : null;
        return new RoomResponse(room.getId(), hotelId, room.getNumber(), room.isAvailable(), room.getTimesBooked());
    }

    private void validateDates(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startDate/endDate are required");
        }
        if (!startDate.isBefore(endDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startDate must be before endDate");
        }
    }
}
