package com.example.hotelbooking.hotel.integration;

import com.example.hotelbooking.hotel.entity.Hotel;
import com.example.hotelbooking.hotel.entity.Room;
import com.example.hotelbooking.hotel.repository.HotelRepository;
import com.example.hotelbooking.hotel.repository.RoomHoldRepository;
import com.example.hotelbooking.hotel.repository.RoomRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class RoomHoldConcurrencyIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired HotelRepository hotelRepository;
    @Autowired RoomRepository roomRepository;
    @Autowired RoomHoldRepository roomHoldRepository;

    private Long roomId;

    @BeforeEach
    void setup() {
        roomHoldRepository.deleteAll();
        roomRepository.deleteAll();
        hotelRepository.deleteAll();

        Hotel h = hotelRepository.save(Hotel.builder().name("H1").address("A1").build());
        Room r = roomRepository.save(Room.builder().hotel(h).number("101").available(true).timesBooked(0).build());
        roomId = r.getId();
    }

    @Test
    void concurrentConfirmAvailability_oneHeld_oneConflict() throws Exception {
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end = start.plusDays(2);

        String body = """
                {"startDate":"%s","endDate":"%s"}
                """.formatted(start, end);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        AtomicReference<Integer> s1 = new AtomicReference<>();
        AtomicReference<Integer> s2 = new AtomicReference<>();

        Callable<Void> t1 = () -> {
            ready.countDown();
            go.await(2, TimeUnit.SECONDS);

            String rid = "RID-" + UUID.randomUUID();
            int st = mockMvc.perform(post("/api/rooms/" + roomId + "/confirm-availability")
                            .with(jwt()
                                    // ✅ Самый надёжный проход PreAuthorize
                                    .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                    // ✅ Оставляем claim тоже, чтобы соответствовать твоей модели
                                    .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                            .header("X-Request-Id", rid)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andReturn().getResponse().getStatus();
            s1.set(st);
            return null;
        };

        Callable<Void> t2 = () -> {
            ready.countDown();
            go.await(2, TimeUnit.SECONDS);

            String rid = "RID-" + UUID.randomUUID();
            int st = mockMvc.perform(post("/api/rooms/" + roomId + "/confirm-availability")
                            .with(jwt()
                                    .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                    .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                            .header("X-Request-Id", rid)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andReturn().getResponse().getStatus();
            s2.set(st);
            return null;
        };

        Future<Void> f1 = pool.submit(t1);
        Future<Void> f2 = pool.submit(t2);

        assertThat(ready.await(2, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(java.util.List.of(s1.get(), s2.get()))
                .contains(200)
                .contains(409);
    }
}
