package com.example.hotelbooking.booking.service;

import com.example.hotelbooking.booking.entity.Booking;
import com.example.hotelbooking.booking.integration.hotel.HotelServiceClient;
import com.example.hotelbooking.booking.integration.hotel.dto.ConfirmAvailabilityRequest;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingHotelResilienceActions {

    private final HotelServiceClient hotelServiceClient;

    @Retry(name = "hotelConfirm")
    @CircuitBreaker(name = "hotelConfirm")
    public void confirmAvailability(Booking booking) {
        String requestId = booking.getRequestId();

        log.info("saga step=HOTEL_CONFIRM_CALL requestId={} bookingId={} roomId={}",
                requestId, booking.getId(), booking.getRoomId());

        try {
            hotelServiceClient.confirmAvailability(
                    booking.getRoomId(),
                    requestId,
                    new ConfirmAvailabilityRequest(booking.getStartDate(), booking.getEndDate())
            );

            log.info("saga step=HOTEL_CONFIRM_OK requestId={} bookingId={} roomId={}",
                    requestId, booking.getId(), booking.getRoomId());

        } catch (FeignException e) {
            if (e.status() == 409) {
                log.info("saga step=HOTEL_CONFIRM_CONFLICT requestId={} bookingId={} roomId={} status=409",
                        requestId, booking.getId(), booking.getRoomId());
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Room is not available for requested dates");
            }
            if (e.status() == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found");
            }
            log.warn("saga step=HOTEL_CONFIRM_ERROR requestId={} bookingId={} roomId={} httpStatus={}",
                    requestId, booking.getId(), booking.getRoomId(), e.status());
            throw e;
        }
    }

    @Retry(name = "hotelCommit")
    @CircuitBreaker(name = "hotelCommit")
    public void commit(Booking booking) {
        String requestId = booking.getRequestId();

        log.info("saga step=HOTEL_COMMIT_CALL requestId={} bookingId={} roomId={}",
                requestId, booking.getId(), booking.getRoomId());

        try {
            hotelServiceClient.commit(booking.getRoomId(), requestId);

            log.info("saga step=HOTEL_COMMIT_OK requestId={} bookingId={} roomId={}",
                    requestId, booking.getId(), booking.getRoomId());

        } catch (FeignException e) {
            if (e.status() == 409) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Commit failed");
            }
            if (e.status() == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found");
            }
            log.warn("saga step=HOTEL_COMMIT_ERROR requestId={} bookingId={} roomId={} httpStatus={}",
                    requestId, booking.getId(), booking.getRoomId(), e.status());
            throw e;
        }
    }
}
