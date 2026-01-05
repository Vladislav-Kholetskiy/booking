package com.example.hotelbooking.booking.service;

import com.example.hotelbooking.booking.api.dto.BookingResponse;
import com.example.hotelbooking.booking.api.dto.CreateBookingRequest;
import com.example.hotelbooking.booking.entity.Booking;
import com.example.hotelbooking.booking.entity.BookingStatus;
import com.example.hotelbooking.booking.repository.BookingRepository;
import com.example.hotelbooking.booking.integration.hotel.HotelServiceClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static org.springframework.http.HttpStatus.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private final BookingSagaCoordinator sagaCoordinator;
    private final BookingRepository bookingRepository;
    private final HotelServiceClient hotelServiceClient;

    @Override
    public BookingResponse createBooking(CreateBookingRequest request, String requestId, Jwt jwt) {
        if (requestId == null || requestId.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "X-Request-Id header is required");
        }
        if (request == null) {
            throw new ResponseStatusException(BAD_REQUEST, "Request body is required");
        }

        validateDates(request.startDate(), request.endDate());

        long userId = requireUid(jwt);

        Booking booking = sagaCoordinator.createOrResume(requestId, userId, request);
        return map(booking);
    }

    @Override
    public BookingResponse getById(long id, Jwt jwt) {
        Booking b = bookingRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Booking not found"));

        long uid = requireUid(jwt);
        boolean isAdmin = hasRole(jwt, "ADMIN");
        if (!isAdmin && b.getUserId() != uid) {
            throw new ResponseStatusException(FORBIDDEN, "Forbidden");
        }
        return map(b);
    }

    @Override
    public List<BookingResponse> list(Long userId, Jwt jwt) {
        long uid = requireUid(jwt);
        boolean isAdmin = hasRole(jwt, "ADMIN");

        long targetUserId = (isAdmin && userId != null) ? userId : uid;

        return bookingRepository.findAllByUserId(targetUserId)
                .stream()
                .map(this::map)
                .toList();
    }

    @Override
    public BookingResponse cancel(long id, String requestId, Jwt jwt) {
        Booking b = bookingRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Booking not found"));

        long uid = requireUid(jwt);
        boolean isAdmin = hasRole(jwt, "ADMIN");
        if (!isAdmin && b.getUserId() != uid) {
            throw new ResponseStatusException(FORBIDDEN, "Forbidden");
        }

        if (b.getStatus() == BookingStatus.CANCELLED) {
            return map(b);
        }

        // ✅ отмена
        b.setStatus(BookingStatus.CANCELLED);
        bookingRepository.save(b);

        // ✅ best-effort release (не ломаем ответ)
        String rid = (requestId != null && !requestId.isBlank()) ? requestId : b.getRequestId();
        if (rid != null && !rid.isBlank()) {
            try {
                log.info("cancel: HOTEL_RELEASE_CALL requestId={} bookingId={} roomId={}", rid, b.getId(), b.getRoomId());
                hotelServiceClient.release(b.getRoomId(), rid);
                log.info("cancel: HOTEL_RELEASE_OK requestId={} bookingId={} roomId={}", rid, b.getId(), b.getRoomId());
            } catch (FeignException fe) {
                log.warn("cancel: HOTEL_RELEASE_FAIL requestId={} bookingId={} roomId={} httpStatus={}",
                        rid, b.getId(), b.getRoomId(), fe.status());
            } catch (Exception e) {
                log.warn("cancel: HOTEL_RELEASE_FAIL requestId={} bookingId={} roomId={} error={}",
                        rid, b.getId(), b.getRoomId(), e.getClass().getSimpleName());
            }
        }

        return map(b);
    }

    private void validateDates(LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new ResponseStatusException(BAD_REQUEST, "startDate and endDate are required");
        }
        if (!start.isBefore(end)) {
            throw new ResponseStatusException(BAD_REQUEST, "startDate must be before endDate");
        }
        // если хочешь строгую бизнес-валидацию:
        // if (start.isBefore(LocalDate.now())) throw new ResponseStatusException(BAD_REQUEST, "startDate must be today or later");
    }

    private long requireUid(Jwt jwt) {
        if (jwt == null) throw new ResponseStatusException(UNAUTHORIZED, "Unauthorized");
        Object v = jwt.getClaim("uid");
        if (v instanceof Integer i) return i.longValue();
        if (v instanceof Long l) return l;
        if (v instanceof String s) return Long.parseLong(s);
        throw new ResponseStatusException(UNAUTHORIZED, "uid claim missing");
    }

    private boolean hasRole(Jwt jwt, String role) {
        String r = jwt.getClaimAsString("role");
        return role.equalsIgnoreCase(r);
    }

    private BookingResponse map(Booking b) {
        return new BookingResponse(
                b.getId(),
                b.getRequestId(),
                b.getUserId(),
                b.getRoomId(),
                b.getStartDate(),
                b.getEndDate(),
                b.getStatus().name(),
                b.getCreatedAt()
        );
    }
}
