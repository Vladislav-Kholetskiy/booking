package com.example.hotelbooking.booking.service;

import com.example.hotelbooking.booking.api.dto.CreateBookingRequest;
import com.example.hotelbooking.booking.entity.Booking;
import com.example.hotelbooking.booking.entity.BookingStatus;
import com.example.hotelbooking.booking.integration.hotel.HotelServiceClient;
import com.example.hotelbooking.booking.integration.hotel.dto.RoomResponse;
import com.example.hotelbooking.booking.repository.BookingRepository;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingSagaCoordinator {

    private final BookingRepository bookingRepository;
    private final HotelServiceClient hotelServiceClient;
    private final PlatformTransactionManager transactionManager;

    private final BookingHotelResilienceActions hotelActions;

    public Booking createOrResume(String requestId, long userId, CreateBookingRequest request) {
        Booking existing = bookingRepository.findByRequestId(requestId).orElse(null);
        if (existing != null) {
            if (existing.getStatus() == BookingStatus.PENDING) {
                log.info("createBooking (resume saga): requestId={}, bookingId={}, status=PENDING",
                        requestId, existing.getId());
                return resumeSaga(existing);
            }
            log.info("createBooking (idempotent hit): requestId={}, bookingId={}, status={}",
                    requestId, existing.getId(), existing.getStatus());
            return existing;
        }

        final Long roomId;
        try {
            roomId = resolveRoomId(requestId, request);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.warn("autoSelect failed: requestId={} error={}", requestId, e.getClass().getSimpleName(), e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Hotel service unavailable");
        }

        Booking pending = createPendingOrReturnExisting(requestId, userId, request, roomId);

        log.info("saga step=PENDING_CREATED requestId={} bookingId={} userId={} roomId={} start={} end={} autoSelect={}",
                requestId, pending.getId(), pending.getUserId(), pending.getRoomId(),
                pending.getStartDate(), pending.getEndDate(), request.autoSelect());

        try {
            hotelActions.confirmAvailability(pending);
            hotelActions.commit(pending);

            Booking confirmed = markStatusRequiresNew(pending.getId(), BookingStatus.CONFIRMED);
            log.info("saga step=CONFIRMED requestId={} bookingId={} status={}",
                    requestId, confirmed.getId(), confirmed.getStatus());
            return confirmed;

        } catch (ResponseStatusException e) {
            compensateCancelAndRelease(pending, e);
            throw e;
        } catch (Exception e) {
            compensateCancelAndRelease(pending, e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Hotel service unavailable");
        }
    }

    private Booking resumeSaga(Booking pending) {
        String requestId = pending.getRequestId();

        try {
            hotelActions.confirmAvailability(pending);
            hotelActions.commit(pending);

            Booking confirmed = markStatusRequiresNew(pending.getId(), BookingStatus.CONFIRMED);
            log.info("saga step=CONFIRMED_AFTER_RESUME requestId={} bookingId={}", requestId, confirmed.getId());
            return confirmed;

        } catch (ResponseStatusException e) {
            compensateCancelAndRelease(pending, e);
            throw e;
        } catch (Exception e) {
            compensateCancelAndRelease(pending, e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Hotel service unavailable");
        }
    }

    private Long resolveRoomId(String requestId, CreateBookingRequest request) {
        if (!Boolean.TRUE.equals(request.autoSelect())) {
            if (request.roomId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "roomId is required when autoSelect=false");
            }
            return request.roomId();
        }

        try {
            List<RoomResponse> recommended = hotelServiceClient.recommendRooms(request.startDate(), request.endDate());
            if (recommended == null || recommended.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "No rooms available for requested dates");
            }
            return recommended.get(0).id();
        } catch (FeignException e) {
            // максимум диагностики
            String body = null;
            try {
                body = e.contentUTF8();
            } catch (Exception ignored) {}

            int st = e.status();
            log.warn("recommendRooms failed: requestId={} httpStatus={} body={}", requestId, st, body);

            if (st == 400) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid dates");
            }
            if (st == 401) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unauthorized to call hotel service");
            }
            if (st == 403) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Forbidden to call hotel service");
            }
            if (st == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel service endpoint not found");
            }
            if (st == 409) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "No rooms available for requested dates");
            }

            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Hotel service unavailable");
        }
    }


    private Booking createPendingOrReturnExisting(String requestId, long userId, CreateBookingRequest request, Long roomId) {
        TransactionTemplate tt = requiresNewTemplate();

        return tt.execute(status -> {
            Booking booking = Booking.builder()
                    .requestId(requestId)
                    .userId(userId)
                    .roomId(roomId)
                    .startDate(request.startDate())
                    .endDate(request.endDate())
                    .status(BookingStatus.PENDING)
                    .createdAt(Instant.now())
                    .build();

            try {
                return bookingRepository.save(booking);
            } catch (DataIntegrityViolationException e) {
                return bookingRepository.findByRequestId(requestId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Request already processed"));
            }
        });
    }

    private Booking markStatusRequiresNew(Long bookingId, BookingStatus status) {
        TransactionTemplate tt = requiresNewTemplate();

        return tt.execute(txStatus -> {
            Booking booking = bookingRepository.findById(bookingId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
            booking.setStatus(status);
            return bookingRepository.save(booking);
        });
    }

    private void compensateCancelAndRelease(Booking booking, Exception cause) {
        String requestId = booking.getRequestId();

        Booking cancelled = markStatusRequiresNew(booking.getId(), BookingStatus.CANCELLED);

        log.warn("saga step=CANCELLED requestId={} bookingId={} reason={}",
                requestId, cancelled.getId(), cause.getClass().getSimpleName());

        try {
            log.info("saga step=HOTEL_RELEASE_CALL requestId={} bookingId={} roomId={}",
                    requestId, cancelled.getId(), cancelled.getRoomId());

            hotelServiceClient.release(cancelled.getRoomId(), requestId);

            log.info("saga step=HOTEL_RELEASE_OK requestId={} bookingId={} roomId={}",
                    requestId, cancelled.getId(), cancelled.getRoomId());
        } catch (Exception releaseError) {
            log.warn("saga step=HOTEL_RELEASE_FAIL requestId={} bookingId={} roomId={} error={}",
                    requestId, cancelled.getId(), cancelled.getRoomId(), releaseError.getClass().getSimpleName());
        }
    }

    private TransactionTemplate requiresNewTemplate() {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt;
    }
}
