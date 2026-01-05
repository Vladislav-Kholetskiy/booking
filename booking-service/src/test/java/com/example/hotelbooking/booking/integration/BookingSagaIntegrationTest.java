package com.example.hotelbooking.booking.integration;

import com.example.hotelbooking.booking.entity.Booking;
import com.example.hotelbooking.booking.entity.BookingStatus;
import com.example.hotelbooking.booking.repository.BookingRepository;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Интеграционные тесты BookingService:
 * - Сага PENDING -> CONFIRMED / CANCELLED
 * - Компенсация release
 * - Idempotency по X-Request-Id
 * - Resume saga для PENDING
 * - Параллельные запросы (две брони на один roomId)
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BookingSagaIntegrationTest {

    private static final WireMockServer WIREMOCK = new WireMockServer(0);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        if (!WIREMOCK.isRunning()) {
            WIREMOCK.start();
        }

        // Важно: направляем FeignClient(name="hotel-service") на WireMock
        r.add("spring.cloud.openfeign.client.config.hotel-service.url",
                () -> "http://localhost:" + WIREMOCK.port());

        // Отключаем Eureka в тестах
        r.add("eureka.client.enabled", () -> "false");
        r.add("eureka.client.register-with-eureka", () -> "false");
        r.add("eureka.client.fetch-registry", () -> "false");
    }

    @BeforeEach
    void resetWiremock() {
        WIREMOCK.resetAll();
    }

    @AfterAll
    static void shutdown() {
        if (WIREMOCK.isRunning()) WIREMOCK.stop();
    }

    @Autowired MockMvc mockMvc;
    @Autowired BookingRepository bookingRepository;

    // -----------------------------
    // Helpers
    // -----------------------------

    private static String createBody(Long roomId, LocalDate start, LocalDate end, boolean autoSelect) {
        String roomPart = (roomId == null) ? "\"roomId\":null" : "\"roomId\":" + roomId;
        return """
                {
                  %s,
                  "startDate":"%s",
                  "endDate":"%s",
                  "autoSelect":%s
                }
                """.formatted(roomPart, start, end, autoSelect);
    }

    private static void stubConfirmHeld(long roomId) {
        WIREMOCK.stubFor(post(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"roomId":%d,"requestId":"RID","result":"HELD"}
                                """.formatted(roomId))));
    }

    private static void stubCommitCommitted(long roomId) {
        WIREMOCK.stubFor(post(urlPathEqualTo("/api/rooms/" + roomId + "/commit"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"roomId":%d,"requestId":"RID","result":"COMMITTED"}
                                """.formatted(roomId))));
    }

    private static void stubReleaseOk(long roomId) {
        WIREMOCK.stubFor(post(urlPathEqualTo("/api/rooms/" + roomId + "/release"))
                .willReturn(aResponse().withStatus(200)));
    }

    private static void stubConfirmConflict(long roomId) {
        WIREMOCK.stubFor(post(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability"))
                .willReturn(aResponse().withStatus(409)));
    }

    private static void stubConfirm503(long roomId) {
        WIREMOCK.stubFor(post(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability"))
                .willReturn(aResponse().withStatus(503)));
    }

    // -----------------------------
    // Tests
    // -----------------------------

    @Test
    @Order(1)
    void happyPath_pendingToConfirmed() throws Exception {
        long roomId = 10L;
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end   = start.plusDays(2);

        stubConfirmHeld(roomId);
        stubCommitCommitted(roomId);

        String rid = "RID-" + UUID.randomUUID();

        mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings")
                        .with(jwt().jwt(j -> j.claim("uid", 1L).claim("role", "USER")))
                        .header("X-Request-Id", rid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(roomId, start, end, false)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestId").value(rid))
                .andExpect(jsonPath("$.roomId").value((int) roomId))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        Booking b = bookingRepository.findByRequestId(rid).orElseThrow();
        assertThat(b.getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability")));
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/commit")));
    }

    @Test
    @Order(2)
    void hotelConfirm409_shouldCancelAndReturn409_andTryRelease() throws Exception {
        long roomId = 11L;
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end   = start.plusDays(2);

        stubConfirmConflict(roomId);
        stubReleaseOk(roomId);

        String rid = "RID-" + UUID.randomUUID();

        mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings")
                        .with(jwt().jwt(j -> j.claim("uid", 2L).claim("role", "USER")))
                        .header("X-Request-Id", rid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(roomId, start, end, false)))
                .andExpect(status().isConflict());

        Booking b = bookingRepository.findByRequestId(rid).orElseThrow();
        assertThat(b.getStatus()).isEqualTo(BookingStatus.CANCELLED);

        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability")));
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/commit")));
        WIREMOCK.verify(moreThanOrExactly(0), postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/release")));
    }

    @Test
    @Order(3)
    void hotelDown503_shouldCancelAndReturn503_andTryRelease() throws Exception {
        long roomId = 12L;
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end   = start.plusDays(2);

        stubConfirm503(roomId);
        stubReleaseOk(roomId);

        String rid = "RID-" + UUID.randomUUID();

        mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings")
                        .with(jwt().jwt(j -> j.claim("uid", 3L).claim("role", "USER")))
                        .header("X-Request-Id", rid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(roomId, start, end, false)))
                .andExpect(status().isServiceUnavailable());

        Booking b = bookingRepository.findByRequestId(rid).orElseThrow();
        assertThat(b.getStatus()).isEqualTo(BookingStatus.CANCELLED);

        WIREMOCK.verify(moreThanOrExactly(1), postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability")));
        WIREMOCK.verify(0, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/commit")));
        WIREMOCK.verify(moreThanOrExactly(0), postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/release")));
    }

    @Test
    @Order(4)
    void idempotentRepeat_sameRequestId_shouldReturnSameBooking_andNotCallHotelAgain() throws Exception {
        long roomId = 13L;
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end   = start.plusDays(2);

        stubConfirmHeld(roomId);
        stubCommitCommitted(roomId);

        String rid = "RID-" + UUID.randomUUID();

        mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings")
                        .with(jwt().jwt(j -> j.claim("uid", 4L).claim("role", "USER")))
                        .header("X-Request-Id", rid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(roomId, start, end, false)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestId").value(rid))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        Booking b1 = bookingRepository.findByRequestId(rid).orElseThrow();

        mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings")
                        .with(jwt().jwt(j -> j.claim("uid", 4L).claim("role", "USER")))
                        .header("X-Request-Id", rid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(roomId, start, end, false)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestId").value(rid))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        Booking b2 = bookingRepository.findByRequestId(rid).orElseThrow();
        assertThat(b2.getId()).isEqualTo(b1.getId());
        assertThat(b2.getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability")));
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/commit")));
    }

    @Test
    @Order(5)
    void resumeSaga_existingPending_shouldFinishToConfirmed() throws Exception {
        long roomId = 14L;
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end   = start.plusDays(2);

        stubConfirmHeld(roomId);
        stubCommitCommitted(roomId);

        String rid = "RID-" + UUID.randomUUID();

        Booking pending = Booking.builder()
                .requestId(rid)
                .userId(5L)
                .roomId(roomId)
                .startDate(start)
                .endDate(end)
                .status(BookingStatus.PENDING)
                .createdAt(Instant.now())
                .build();
        bookingRepository.save(pending);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings")
                        .with(jwt().jwt(j -> j.claim("uid", 5L).claim("role", "USER")))
                        .header("X-Request-Id", rid)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(roomId, start, end, false)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requestId").value(rid))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        Booking after = bookingRepository.findByRequestId(rid).orElseThrow();
        assertThat(after.getId()).isEqualTo(pending.getId());
        assertThat(after.getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability")));
        WIREMOCK.verify(1, postRequestedFor(urlPathEqualTo("/api/rooms/" + roomId + "/commit")));
    }

    @Test
    @Order(6)
    void parallelTwoBookings_sameRoom_oneConfirmed_oneConflict() throws Exception {
        long roomId = 15L;
        LocalDate start = LocalDate.now().plusDays(1);
        LocalDate end   = start.plusDays(2);

        String scenario = "parallel-confirm";

        // первый confirm=200
        WIREMOCK.stubFor(post(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability"))
                .inScenario(scenario)
                .whenScenarioStateIs(STARTED)
                .willSetStateTo("FIRST_DONE")
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"roomId":%d,"requestId":"RID","result":"HELD"}
                                """.formatted(roomId))));

        // второй confirm=409
        WIREMOCK.stubFor(post(urlPathEqualTo("/api/rooms/" + roomId + "/confirm-availability"))
                .inScenario(scenario)
                .whenScenarioStateIs("FIRST_DONE")
                .willReturn(aResponse().withStatus(409)));

        stubCommitCommitted(roomId);
        stubReleaseOk(roomId);

        String rid1 = "RID-" + UUID.randomUUID();
        String rid2 = "RID-" + UUID.randomUUID();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        AtomicReference<Integer> st1 = new AtomicReference<>();
        AtomicReference<Integer> st2 = new AtomicReference<>();

        Callable<Void> c1 = () -> {
            ready.countDown();
            go.await(2, TimeUnit.SECONDS);
            int status = mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings")
                            .with(jwt().jwt(j -> j.claim("uid", 6L).claim("role", "USER")))
                            .header("X-Request-Id", rid1)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody(roomId, start, end, false)))
                    .andReturn().getResponse().getStatus();
            st1.set(status);
            return null;
        };

        Callable<Void> c2 = () -> {
            ready.countDown();
            go.await(2, TimeUnit.SECONDS);
            int status = mockMvc.perform(MockMvcRequestBuilders.post("/api/bookings")
                            .with(jwt().jwt(j -> j.claim("uid", 7L).claim("role", "USER")))
                            .header("X-Request-Id", rid2)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody(roomId, start, end, false)))
                    .andReturn().getResponse().getStatus();
            st2.set(status);
            return null;
        };

        Future<Void> f1 = pool.submit(c1);
        Future<Void> f2 = pool.submit(c2);

        assertThat(ready.await(2, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        pool.shutdownNow();

        List<Integer> statuses = List.of(st1.get(), st2.get());
        assertThat(statuses).contains(201);
        assertThat(statuses).contains(409);

        Booking b1 = bookingRepository.findByRequestId(rid1).orElseThrow();
        Booking b2 = bookingRepository.findByRequestId(rid2).orElseThrow();

        assertThat(List.of(b1.getStatus(), b2.getStatus()))
                .contains(BookingStatus.CONFIRMED, BookingStatus.CANCELLED);
    }
}
