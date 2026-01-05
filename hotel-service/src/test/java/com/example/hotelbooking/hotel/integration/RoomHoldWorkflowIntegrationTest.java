package com.example.hotelbooking.hotel.integration;

import com.example.hotelbooking.hotel.entity.Hotel;
import com.example.hotelbooking.hotel.entity.Room;
import com.example.hotelbooking.hotel.entity.RoomHoldStatus;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class RoomHoldWorkflowIntegrationTest {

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

    // -----------------------------
    // INTERNAL: commit/release
    // -----------------------------

    @Test
    void commit_withoutHold_should409() throws Exception {
        String rid = "RID-" + UUID.randomUUID();

        mockMvc.perform(post("/api/rooms/" + roomId + "/commit")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .header("X-Request-Id", rid))
                .andExpect(status().isConflict());
    }

    @Test
    void commit_idempotent_shouldNotIncrementTimesBookedTwice() throws Exception {
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end = start.plusDays(2);

        String rid = "RID-" + UUID.randomUUID();

        String body = """
                {"startDate":"%s","endDate":"%s"}
                """.formatted(start, end);

        // confirm -> HELD
        mockMvc.perform(post("/api/rooms/" + roomId + "/confirm-availability")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .header("X-Request-Id", rid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("HELD"));

        long before = roomRepository.findById(roomId).orElseThrow().getTimesBooked();

        // commit #1
        mockMvc.perform(post("/api/rooms/" + roomId + "/commit")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .header("X-Request-Id", rid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("COMMITTED"));

        long after1 = roomRepository.findById(roomId).orElseThrow().getTimesBooked();
        assertThat(after1).isEqualTo(before + 1);

        // commit #2 (идемпотентность)
        mockMvc.perform(post("/api/rooms/" + roomId + "/commit")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .header("X-Request-Id", rid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("COMMITTED"));

        long after2 = roomRepository.findById(roomId).orElseThrow().getTimesBooked();
        assertThat(after2).isEqualTo(after1); // не увеличилось второй раз

        // release после commit -> noop (COMMITTED не трогаем)
        mockMvc.perform(post("/api/rooms/" + roomId + "/release")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .header("X-Request-Id", rid))
                .andExpect(status().isOk());

        // HOLD статус должен быть COMMITTED
        var hold = roomHoldRepository.findByRoomIdAndRequestId(roomId, rid).orElseThrow();
        assertThat(hold.getStatus()).isEqualTo(RoomHoldStatus.COMMITTED);
    }

    @Test
    void release_held_shouldBecomeReleased_andSecondReleaseNoop() throws Exception {
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end = start.plusDays(2);

        String rid = "RID-" + UUID.randomUUID();

        String body = """
                {"startDate":"%s","endDate":"%s"}
                """.formatted(start, end);

        // confirm -> HELD
        mockMvc.perform(post("/api/rooms/" + roomId + "/confirm-availability")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .header("X-Request-Id", rid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("HELD"));

        // release #1 -> RELEASED
        mockMvc.perform(post("/api/rooms/" + roomId + "/release")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .header("X-Request-Id", rid))
                .andExpect(status().isOk());

        var hold1 = roomHoldRepository.findByRoomIdAndRequestId(roomId, rid).orElseThrow();
        assertThat(hold1.getStatus()).isEqualTo(RoomHoldStatus.RELEASED);

        // release #2 -> noop (но 200)
        mockMvc.perform(post("/api/rooms/" + roomId + "/release")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .header("X-Request-Id", rid))
                .andExpect(status().isOk());

        var hold2 = roomHoldRepository.findByRoomIdAndRequestId(roomId, rid).orElseThrow();
        assertThat(hold2.getStatus()).isEqualTo(RoomHoldStatus.RELEASED);
    }

    // -----------------------------
    // PUBLIC: dates validation + roles
    // -----------------------------

    @Test
    void getFreeRooms_invalidDates_should400() throws Exception {
        LocalDate d = LocalDate.now().plusDays(5);

        mockMvc.perform(get("/api/rooms")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
                                .jwt(j -> j.claim("role", "USER").subject("u1")))
                        .param("startDate", d.toString())
                        .param("endDate", d.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void userCannotCreateRoom_should403() throws Exception {
        String body = """
                {"hotelId":1,"number":"999"}
                """;

        mockMvc.perform(post("/api/rooms")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
                                .jwt(j -> j.claim("role", "USER").subject("u1")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void serviceCannotAccessPublicRoomsList_should403_or401() throws Exception {
        // По твоей логике: public endpoints разрешены USER/ADMIN.
        // SERVICE токен аутентифицирован, но не авторизован -> 403.
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end = start.plusDays(2);

        mockMvc.perform(get("/api/rooms")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_SERVICE"))
                                .jwt(j -> j.claim("role", "SERVICE").subject("booking-service")))
                        .param("startDate", start.toString())
                        .param("endDate", end.toString()))
                .andExpect(status().isForbidden());
    }
}
