package com.example.hotelbooking.hotel.service;

import com.example.hotelbooking.hotel.entity.Room;
import com.example.hotelbooking.hotel.entity.RoomHold;
import com.example.hotelbooking.hotel.entity.RoomHoldStatus;
import com.example.hotelbooking.hotel.internal.dto.ConfirmAvailabilityRequest;
import com.example.hotelbooking.hotel.internal.dto.RoomActionResponse;
import com.example.hotelbooking.hotel.repository.RoomHoldRepository;
import com.example.hotelbooking.hotel.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.EnumSet;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoomHoldWorkflow {

    private final RoomRepository roomRepository;
    private final RoomHoldRepository roomHoldRepository;

    @Transactional
    public RoomActionResponse confirmAvailability(Long roomId, String requestId, ConfirmAvailabilityRequest request) {
        // ВАЖНО: блокируем строку Room на время транзакции, чтобы не было гонок "две брони одновременно"
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        // Идемпотентность: если HOLD уже есть по (roomId, requestId) — возвращаем стабильный ответ
        RoomHold existing = roomHoldRepository.findByRoomIdAndRequestId(roomId, requestId).orElse(null);
        if (existing != null) {
            log.info("confirmAvailability (idempotent hit): requestId={}, roomId={}, status={}",
                    requestId, roomId, existing.getStatus());
            return new RoomActionResponse(roomId, requestId, existing.getStatus().name());
        }

        boolean overlap = roomHoldRepository.existsByRoomIdAndStatusInAndRequestIdNotAndStartDateLessThanAndEndDateGreaterThan(
                roomId,
                EnumSet.of(RoomHoldStatus.HELD, RoomHoldStatus.COMMITTED),
                requestId,
                request.endDate(),
                request.startDate()
        );

        if (overlap) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Room is not available for requested dates");
        }

        RoomHold hold = RoomHold.builder()
                .roomId(roomId)
                .requestId(requestId)
                .startDate(request.startDate())
                .endDate(request.endDate())
                .status(RoomHoldStatus.HELD)
                .createdAt(Instant.now())
                .build();

        try {
            roomHoldRepository.save(hold);
        } catch (DataIntegrityViolationException e) {
            // На всякий случай: если в гонке успели создать HOLD этим же requestId, возвращаем его
            RoomHold raced = roomHoldRepository.findByRoomIdAndRequestId(roomId, requestId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Request already processed"));
            return new RoomActionResponse(roomId, requestId, raced.getStatus().name());
        }

        log.info("confirmAvailability: requestId={}, roomId={}, result=HELD start={} end={}",
                requestId, roomId, request.startDate(), request.endDate());

        return new RoomActionResponse(room.getId(), requestId, "HELD");
    }

    @Transactional
    public RoomActionResponse commit(Long roomId, String requestId) {
        // Блокируем Room, чтобы timesBooked инкрементился корректно при конкуренции
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));

        RoomHold hold = roomHoldRepository.findByRoomIdAndRequestId(roomId, requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No HOLD exists to commit"));

        if (hold.getStatus() == RoomHoldStatus.COMMITTED) {
            log.info("commit (idempotent hit): requestId={}, roomId={}, result=COMMITTED", requestId, roomId);
            return new RoomActionResponse(roomId, requestId, "COMMITTED");
        }
        if (hold.getStatus() == RoomHoldStatus.RELEASED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "HOLD already released");
        }

        hold.setStatus(RoomHoldStatus.COMMITTED);
        roomHoldRepository.save(hold);

        room.setTimesBooked(room.getTimesBooked() + 1);
        roomRepository.save(room);

        log.info("commit: requestId={}, roomId={}, result=COMMITTED timesBooked={}",
                requestId, roomId, room.getTimesBooked());

        return new RoomActionResponse(roomId, requestId, "COMMITTED");
    }

    @Transactional
    public void release(Long roomId, String requestId) {
        RoomHold hold = roomHoldRepository.findByRoomIdAndRequestId(roomId, requestId).orElse(null);
        if (hold == null) {
            log.info("release (noop): requestId={}, roomId={}, reason=NO_HOLD", requestId, roomId);
            return;
        }

        if (hold.getStatus() == RoomHoldStatus.RELEASED) {
            log.info("release (idempotent hit): requestId={}, roomId={}, status=RELEASED", requestId, roomId);
            return;
        }

        if (hold.getStatus() == RoomHoldStatus.COMMITTED) {
            log.info("release (noop): requestId={}, roomId={}, reason=COMMITTED", requestId, roomId);
            return;
        }

        hold.setStatus(RoomHoldStatus.RELEASED);
        roomHoldRepository.save(hold);

        log.info("release: requestId={}, roomId={}, result=RELEASED", requestId, roomId);
    }
}
