package TripService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import TripService.bus.entity.BusStatus;
import TripService.bus.repository.BusRepository;
import TripService.trip.entity.Trip;
import TripService.trip.repository.TripRepository;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.springframework.jdbc.core.simple.JdbcClient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TripApiFixtures.class)
class TripServiceApiTests {

    private static final TestTokenIssuer ISSUER = new TestTokenIssuer();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void configureKeys(DynamicPropertyRegistry properties) {
        properties.add("trip.jwt.issuer", () -> "https://issuer.test");
        properties.add("trip.jwt.audience", () -> "trip-service");
        properties.add("trip.jwt.jwks-uri", ISSUER::keysUrl);
    }

    @AfterAll
    static void stopKeyServer() {
        ISSUER.close();
    }

    @TestConfiguration
    static class AdminClient {
        @Bean
        MockMvcBuilderCustomizer adminRequests() throws Exception {
            var token = ISSUER.token("ADMIN", "trip-service", Instant.now().plusSeconds(3600));
            return builder -> builder.defaultRequest(get("/").header("Authorization", "Bearer " + token));
        }
    }

    @Test
    void jwtProtectsAdministrationOverHttp() throws Exception {
        var future = Instant.now().plusSeconds(600);
        var client = ISSUER.token("CLIENT", "trip-service", future);
        var admin = ISSUER.token("ADMIN", "trip-service", future);
        for (String route : new String[]{"/api/trips", "/api/buses"}) {
            assertThat(httpStatus("GET", route, null)).isEqualTo(401);
            assertThat(httpStatus("POST", route, null)).isEqualTo(401);
            assertThat(httpStatus("PUT", route + "/1", client)).isEqualTo(403);
            assertThat(httpStatus("DELETE", route + "/1", client)).isEqualTo(403);
            assertThat(httpStatus("GET", route, admin)).isEqualTo(200);
        }
        assertThat(httpStatus("POST", "/api/trips/1/open", client)).isEqualTo(403);
        assertThat(httpStatus("GET", "/api/trips", "invalid")).isEqualTo(401);
        assertThat(httpStatus("GET", "/api/trips", ISSUER.token("ADMIN", "employee-service", future))).isEqualTo(401);
        assertThat(httpStatus("GET", "/api/trips", ISSUER.token("ADMIN", "trip-service",
                Instant.now().minusSeconds(300)))).isEqualTo(401);
        assertThat(httpStatus("GET", "/api/public/trips", null)).isEqualTo(200);
    }

    private int httpStatus(String method, String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (token != null) request.header("Authorization", "Bearer " + token);
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }

    @Test
    void publishingAnExistingDraftMakesItVisibleToCustomers() throws Exception {
        long bus = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        long trip = createTrip("VN01", bus, "SGN", "DLT", LocalDate.now().plusYears(1).toString(), "21:00:00");
        String path = "/api/public/trips/" + trip;
        assertThat(httpStatus("GET", path, null)).isEqualTo(404);
        mvc.perform(post("/api/trips/{id}/open", trip)).andExpect(status().isConflict());
        assignTestDriver(trip);
        mvc.perform(post("/api/trips/{id}/open", trip))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"));
        assertThat(httpStatus("GET", path, null)).isEqualTo(200);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired private JdbcClient dispatchDb;

    private void assignTestDriver(long trip) {
        long driver = TestDriver.id(dispatchDb);
        dispatchDb.sql("""
                UPDATE trips SET driver_id = ?, ends_at = ((departure_date + departure_time)
                        AT TIME ZONE 'Asia/Ho_Chi_Minh') + interval '2 hours' WHERE id = ?
                """).params(driver, trip).update();
    }

    @Autowired
    private BusRepository busRepository;

    @Autowired
    private TripRepository tripRepository;

    @BeforeEach
    void cleanDatabase() {
        dispatchDb.sql("DELETE FROM orders").update();
        tripRepository.deleteAllInBatch();
        busRepository.deleteAllInBatch();
    }

    @Test
    void busCrudReturnsDtosAndPagination() throws Exception {
        String created = mvc.perform(post("/api/buses").contentType(MediaType.APPLICATION_JSON)
                        .content(busJson("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdAt").isString())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(created, "$.id")).longValue();
        String createdAt = JsonPath.read(created, "$.createdAt");

        mvc.perform(get("/api/buses/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.busCode").value("BUS-001"))
                .andExpect(jsonPath("$.seatCount").value(22))
                .andExpect(jsonPath("$.createdAt").value(createdAt));
        mvc.perform(get("/api/buses").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].createdAt").value(createdAt))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.page").value(0));
        mvc.perform(put("/api/buses/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(busJson("BUS-001", "51B-123.45", 34, BusStatus.INACTIVE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seatCount").value(34))
                .andExpect(jsonPath("$.createdAt").value(createdAt))
                .andExpect(jsonPath("$.status").value("INACTIVE"));
        mvc.perform(delete("/api/buses/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/buses/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void rejectsDuplicateBusCodeAndPlateNumber() throws Exception {
        createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        mvc.perform(post("/api/buses").contentType(MediaType.APPLICATION_JSON)
                        .content(busJson("BUS-001", "51B-999.99", 22, BusStatus.ACTIVE)))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/buses").contentType(MediaType.APPLICATION_JSON)
                        .content(busJson("BUS-002", "51B-123.45", 22, BusStatus.ACTIVE)))
                .andExpect(status().isConflict());
        assertThat(busRepository.count()).isEqualTo(1);
    }

    @Test
    void validatesBusFieldsAndReturnsFieldErrors() throws Exception {
        mvc.perform(post("/api/buses").contentType(MediaType.APPLICATION_JSON)
                        .content(busJson("   ", "51B-123.45", 0, BusStatus.ACTIVE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.busCode").exists())
                .andExpect(jsonPath("$.errors.seatCount").exists());
        assertThat(busRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/buses?page=-1", "/api/buses?size=0", "/api/buses?size=101",
            "/api/buses/0", "/api/trips?busId=-1", "/api/trips?page=-1",
            "/api/trips?size=101", "/api/trips?departureDate=invalid", "/api/trips/-1"
    })
    void rejectsInvalidPathAndQueryParameters(String uri) throws Exception {
        mvc.perform(get(uri)).andExpect(status().isBadRequest());
    }

    @Test
    void missingResourcesReturnNotFound() throws Exception {
        mvc.perform(get("/api/buses/999999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/trips/999999")).andExpect(status().isNotFound());
        mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", 999999, "SGN", "DLT", "2026-12-01", "21:00:00")))
                .andExpect(status().isNotFound());
    }

    @Test
    void malformedPayloadReturnsBadRequest() throws Exception {
        mvc.perform(post("/api/buses").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/buses").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"busCode":"BUS-001","plateNumber":"51B-123.45","type":"Bus",
                                 "seatCount":22,"status":"UNKNOWN"}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tripCrudInitializesSeatsFromBusAndReturnsNestedBusDto() throws Exception {
        long busId = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        long tripId = createTrip("VN01", busId, "SGN", "DLT", "2026-12-01", "21:00:00");

        mvc.perform(get("/api/trips/{id}", tripId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bus.id").value(busId))
                .andExpect(jsonPath("$.emptySeats").value(22));
        mvc.perform(put("/api/trips/{id}", tripId).contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", busId, "SGN", "NHA", "2026-12-01", "21:00:00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.destination").value("NHA"))
                .andExpect(jsonPath("$.emptySeats").value(22));
        mvc.perform(delete("/api/trips/{id}", tripId)).andExpect(status().isNoContent());
        mvc.perform(get("/api/trips/{id}", tripId)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/buses/{id}", busId)).andExpect(status().isNoContent());
    }

    @Test
    void tripSearchCombinesFiltersAndPaginates() throws Exception {
        long firstBus = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        long secondBus = createBus("BUS-002", "51B-678.90", 34, BusStatus.ACTIVE);
        createTrip("VN01", firstBus, "SGN", "DLT", "2026-12-01", "21:00:00");
        createTrip("VN02", secondBus, "SGN", "DLT", "2026-12-01", "22:00:00");
        createTrip("VN03", firstBus, "SGN", "NHA", "2026-12-02", "21:00:00");

        mvc.perform(get("/api/trips").param("departure", " sgn ").param("destination", "dlt")
                        .param("departureDate", "2026-12-01").param("size", "1").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].tripCode").value("VN02"));
        mvc.perform(get("/api/trips").param("busId", Long.toString(firstBus)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/trips").param("destination", "HAN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = BusStatus.class, names = {"MAINTENANCE", "INACTIVE"})
    void rejectsTripsAssignedToUnavailableBus(BusStatus busStatus) throws Exception {
        long busId = createBus("BUS-001", "51B-123.45", 22, busStatus);
        mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", busId, "SGN", "DLT", "2026-12-01", "21:00:00")))
                .andExpect(status().isConflict());
        assertThat(tripRepository.count()).isZero();
    }

    @Test
    void validatesRouteAndTripFields() throws Exception {
        long busId = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", busId, " SGN ", "sgn", "2026-12-01", "21:00:00")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tripCode":"VN01","busId":%d,"departure":"SGN","destination":"DLT",
                                 "departureDate":"2026-12-01","price":-1}
                                """.formatted(busId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.departureTime").exists())
                .andExpect(jsonPath("$.errors.price").exists());
    }

    @Test
    void preventsDuplicateTripCodesAndDepartureAssignments() throws Exception {
        long firstBus = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        long secondBus = createBus("BUS-002", "51B-678.90", 34, BusStatus.ACTIVE);
        createTrip("VN01", firstBus, "SGN", "DLT", "2026-12-01", "21:00:00");

        mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", secondBus, "SGN", "NHA", "2026-12-01", "22:00:00")))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN02", firstBus, "SGN", "NHA", "2026-12-01", "21:00:00")))
                .andExpect(status().isConflict());
        createTrip("VN02", secondBus, "SGN", "NHA", "2026-12-01", "21:00:00");
        assertThat(tripRepository.count()).isEqualTo(2);
    }

    @Test
    void conflictingUpdatesLeaveExistingDataUnchanged() throws Exception {
        long firstBus = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        long secondBus = createBus("BUS-002", "51B-678.90", 34, BusStatus.ACTIVE);
        createTrip("VN01", firstBus, "SGN", "DLT", "2026-12-01", "21:00:00");
        long tripId = createTrip("VN02", firstBus, "SGN", "NHA", "2026-12-01", "22:00:00");

        mvc.perform(put("/api/trips/{id}", tripId).contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN02", firstBus, "SGN", "NHA", "2026-12-01", "21:00:00")))
                .andExpect(status().isConflict());
        mvc.perform(put("/api/trips/{id}", tripId).contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", firstBus, "SGN", "NHA", "2026-12-01", "22:00:00")))
                .andExpect(status().isConflict());
        mvc.perform(put("/api/buses/{id}", secondBus).contentType(MediaType.APPLICATION_JSON)
                        .content(busJson("BUS-002", "51B-123.45", 34, BusStatus.ACTIVE)))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/trips/{id}", tripId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tripCode").value("VN02"))
                .andExpect(jsonPath("$.departureTime").value("22:00:00"));
        assertThat(busRepository.findById(secondBus).orElseThrow().getPlateNumber()).isEqualTo("51B-678.90");
    }

    @Test
    void simultaneousAssignmentsToSameBusAndDepartureAllowOnlyOneTrip() throws Exception {
        long busId = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        CyclicBarrier start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                                .content(tripJson("VN01", busId, "SGN", "DLT", "2026-12-01", "21:00:00")))
                        .andReturn().getResponse().getStatus();
            });
            var second = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                                .content(tripJson("VN02", busId, "SGN", "NHA", "2026-12-01", "21:00:00")))
                        .andReturn().getResponse().getStatus();
            });
            assertThat(new Integer[] {first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)})
                    .containsExactlyInAnyOrder(201, 409);
        }
        assertThat(tripRepository.count()).isEqualTo(1);
    }

    @Test
    void preventsDeletingAssignedBusAndChangingItsSeatCount() throws Exception {
        long busId = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        createTrip("VN01", busId, "SGN", "DLT", "2026-12-01", "21:00:00");

        mvc.perform(delete("/api/buses/{id}", busId)).andExpect(status().isConflict());
        mvc.perform(put("/api/buses/{id}", busId).contentType(MediaType.APPLICATION_JSON)
                        .content(busJson("BUS-001", "51B-123.45", 34, BusStatus.ACTIVE)))
                .andExpect(status().isConflict());
        assertThat(busRepository.findById(busId).orElseThrow().getSeatCount()).isEqualTo(22);
    }

    @Test
    void reassignsUnbookedTripAndUsesNewBusCapacity() throws Exception {
        long firstBus = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        long secondBus = createBus("BUS-002", "51B-678.90", 34, BusStatus.ACTIVE);
        long tripId = createTrip("VN01", firstBus, "SGN", "DLT", "2026-12-01", "21:00:00");

        mvc.perform(put("/api/trips/{id}", tripId).contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", secondBus, "SGN", "DLT", "2026-12-01", "21:00:00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bus.id").value(secondBus))
                .andExpect(jsonPath("$.emptySeats").value(34));
    }

    @Test
    void preservesBookedSeatCountAndRejectsReassignmentOrDeletion() throws Exception {
        long firstBus = createBus("BUS-001", "51B-123.45", 22, BusStatus.ACTIVE);
        long secondBus = createBus("BUS-002", "51B-678.90", 34, BusStatus.ACTIVE);
        // Simulate inventory already changed by the booking workflow.
        Trip trip = tripRepository.saveAndFlush(new Trip("VN01", busRepository.findById(firstBus).orElseThrow(),
                "SGN", "DLT", LocalDate.of(2026, 12, 1), LocalTime.of(21, 0),
                new BigDecimal("300000.00")));
        dispatchDb.sql("UPDATE trips SET empty_seats = 20 WHERE id = ?").param(trip.getId()).update();
        dispatchDb.sql("""
                INSERT INTO orders(pnr_code, customer_name, customer_phone, trip_id, total_price, status, original_seats, expires_at)
                VALUES ('OCCUPIED', 'Test', '0900000000', ?, 600000, 'PAID', '1A1,1B1', now())
                """).param(trip.getId()).update();

        mvc.perform(put("/api/trips/{id}", trip.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", firstBus, "SGN", "DLT", "2026-12-01", "21:00:00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emptySeats").value(20));
        mvc.perform(put("/api/trips/{id}", trip.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson("VN01", secondBus, "SGN", "DLT", "2026-12-01", "21:00:00")))
                .andExpect(status().isConflict());
        mvc.perform(delete("/api/trips/{id}", trip.getId())).andExpect(status().isConflict());
        mvc.perform(get("/api/trips/{id}", trip.getId())).andExpect(jsonPath("$.emptySeats").value(20));
    }

    private long createBus(String code, String plate, int seats, BusStatus busStatus) throws Exception {
        MvcResult result = mvc.perform(post("/api/buses").contentType(MediaType.APPLICATION_JSON)
                        .content(busJson(code, plate, seats, busStatus)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private long createTrip(String code, long busId, String departure, String destination,
            String date, String time) throws Exception {
        MvcResult result = mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON)
                        .content(tripJson(code, busId, departure, destination, date, time)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private String busJson(String code, String plate, int seats, BusStatus busStatus) {
        return """
                {"busCode":"%s","plateNumber":"%s","type":"Limousine",
                 "seatCount":%d,"status":"%s"}
                """.formatted(code, plate, seats, busStatus);
    }

    @Nested
    @Import(AdminClient.class)
    class Lifecycle {
        @Autowired JdbcClient db;
        private long bus;
        private long trip;
        private String date;

        @BeforeEach
        void createOpenTrip() throws Exception {
            date = LocalDate.now().plusYears(1).toString();
            bus = createBus("B2-BUS", "51B-999.01", 22, BusStatus.ACTIVE);
            trip = createTrip("B2", bus, "SGN", "DLT", date, "10:00:00");
            assignTestDriver(trip);
            changeStatus("OPEN", 200);
        }

        @AfterEach
        void removeTestOrders() {
            db.sql("DELETE FROM orders WHERE trip_id = ?").param(trip).update();
        }

        @Test
        void driverAssignmentsIncludeCurrentTripsInDepartureOrder() throws Exception {
            long driver = TestDriver.id(db);
            long cancelled = createTrip("B2-CANCELLED", bus, "SGN", "DLT", date, "11:00:00");
            assignTestDriver(cancelled);
            mvc.perform(patch("/api/trips/{id}/status", cancelled).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"CANCELLED\"}")).andExpect(status().isOk());
            createTrip("B2-UNASSIGNED", bus, "SGN", "DLT", date, "12:00:00");
            long draft = createTrip("B2-DRAFT", bus, "SGN", "DLT", date, "13:00:00");
            assignTestDriver(draft);

            mvc.perform(get("/api/trips/assignments").param("driverId", String.valueOf(driver)).param("size", "1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].tripCode").value("B2"))
                    .andExpect(jsonPath("$.content[0].busPlate").value("51B-999.01"));
            mvc.perform(get("/api/trips/assignments").param("driverId", String.valueOf(driver))
                            .param("size", "1").param("page", "1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].tripCode").value("B2-DRAFT"));
            mvc.perform(get("/api/trips/assignments").param("driverId", String.valueOf(driver + 1)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        }

        @Test
        void transitionsFollowDepartureTimeAndTerminalStates() throws Exception {
            changeStatus("COMPLETED", 409);
            changeStatus("DEPARTED", 409);
            changeStatus("DRAFT", 200);
            changeStatus("OPEN", 200);
            db.sql("UPDATE trips SET departure_date = CURRENT_DATE - 1 WHERE id = ?").param(trip).update();
            changeStatus("DEPARTED", 200);
            changeStatus("DEPARTED", 200);
            changeStatus("OPEN", 409);
            changeStatus("CANCELLED", 409);
            edit(bus, "HAN", 409);
            changeStatus("COMPLETED", 200);
            changeStatus("DRAFT", 409);
        }

        @Test
        void paidTicketProtectsRouteTimeAndPriceButAllowsCompatibleBus() throws Exception {
            long order = insertOrder("PAID", "1A1", 0);
            db.sql("UPDATE trips SET empty_seats = 21 WHERE id = ?").param(trip).update();
            long compatible = createBus("B2-OTHER", "51B-999.02", 22, BusStatus.ACTIVE);
            long smaller = createBus("B2-SMALL", "51B-999.03", 12, BusStatus.ACTIVE);
            edit(bus, "HAN", 409);
            mvc.perform(put("/api/trips/{id}", trip).contentType(MediaType.APPLICATION_JSON)
                    .content(tripJson("B2", bus, "SGN", "DLT", date, "11:00:00"))).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value("Không thể đổi lộ trình hoặc giờ xuất bến vì chuyến vẫn còn vé hiệu lực."));
            changeStatus("DRAFT", 409);
            changeStatus("CANCELLED", 409);
            edit(smaller, "DLT", 409);
            db.sql("UPDATE buses SET seat_layout_version = 'OTHER_LAYOUT' WHERE id = ?").param(compatible).update();
            edit(compatible, "DLT", 409);
            db.sql("UPDATE buses SET seat_layout_version = 'ABC_ROW_V1' WHERE id = ?").param(compatible).update();
            mvc.perform(put("/api/trips/{id}", trip).contentType(MediaType.APPLICATION_JSON)
                    .content(tripJson("B2", compatible, "SGN", "DLT", date, "10:00:00").replace("300000.00", "400000.00")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.emptySeats").value(21))
                    .andExpect(jsonPath("$.price").value(400000));
            assertThat(db.sql("SELECT total_price FROM orders WHERE id = ?").param(order).query(BigDecimal.class).single())
                    .isEqualByComparingTo("300000.00");
        }

        @Test
        void publicSearchCountsOnlySeatsThatAreFreeToBook() throws Exception {
            String publicTrip = "/api/public/trips/" + trip;
            String hold = "/api/trips/" + trip + "/holds/1A1";
            String owner = "{\"ownerToken\":\"9c09086f-b9d8-417a-bc2c-f1169a4756d9\"}";
            mvc.perform(put(hold).contentType(MediaType.APPLICATION_JSON).content(owner)).andExpect(status().isOk());
            mvc.perform(get(publicTrip)).andExpect(status().isOk()).andExpect(jsonPath("$.availableSeats").value(21));

            db.sql("UPDATE trips SET empty_seats = 1 WHERE id = ?").param(trip).update();
            mvc.perform(get(publicTrip)).andExpect(status().isNotFound());
            mvc.perform(get("/api/public/trips")).andExpect(jsonPath("$.totalElements").value(0));
            db.sql("UPDATE trip_seat_holds SET expires_at = CURRENT_TIMESTAMP WHERE trip_id = ?").param(trip).update();
            mvc.perform(get(publicTrip)).andExpect(status().isOk()).andExpect(jsonPath("$.availableSeats").value(1));
        }

        @Test
        void holdsBlockEditsCloseCancelAndDeletionUntilReleasedOrExpired() throws Exception {
            long other = createBus("B2-OTHER", "51B-999.02", 22, BusStatus.ACTIVE);
            String holder = "{\"ownerToken\":\"9c09086f-b9d8-417a-bc2c-f1169a4756d9\"}";
            String path = "/api/trips/" + trip + "/holds/1A1";
            mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(holder)).andExpect(status().isOk());
            edit(other, "DLT", 409);
            edit(bus, "HAN", 409);
            changeStatus("DRAFT", 409);
            changeStatus("CANCELLED", 409);
            mvc.perform(delete("/api/trips/{id}", trip)).andExpect(status().isConflict());
            mvc.perform(delete(path).contentType(MediaType.APPLICATION_JSON).content(holder)).andExpect(status().isNoContent());
            edit(other, "DLT", 200);
            mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(holder)).andExpect(status().isOk());
            db.sql("UPDATE trip_seat_holds SET expires_at = CURRENT_TIMESTAMP - interval '1 second' WHERE trip_id = ?")
                    .param(trip).update();
            changeStatus("CANCELLED", 200);
            changeStatus("OPEN", 409);
            mvc.perform(delete("/api/trips/{id}", trip)).andExpect(status().isNoContent());
        }

        @Test
        void cancellationRequiresRefundConfirmationAndRetainsTicketHistory() throws Exception {
            long order = insertOrder("CANCELLED", "1A1", 300000);
            changeStatus("DRAFT", 409);
            changeStatus("CANCELLED", 409);
            String path = "/api/trips/" + trip + "/refunds/" + order + "/confirmation";
            for (int retry = 0; retry < 2; retry++) {
                mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"reference\":\"receipt-123\"}"))
                        .andExpect(status().isNoContent());
            }
            mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content("{\"reference\":\"different\"}"))
                    .andExpect(status().isConflict());
            long other = createBus("B2-OTHER", "51B-999.02", 22, BusStatus.ACTIVE);
            edit(other, "DLT", 200);
            db.sql("UPDATE orders SET original_seats = '1Z1' WHERE id = ?").param(order).update();
            edit(bus, "DLT", 409);
            changeStatus("CANCELLED", 200);
            mvc.perform(delete("/api/trips/{id}", trip)).andExpect(status().isConflict());
        }

        private long insertOrder(String state, String seats, int refund) {
            db.sql("""
                    INSERT INTO users(username,password_hash,role) VALUES ('b2-test','unused','CLIENT')
                    ON CONFLICT(username) DO NOTHING
                    """).update();
            return db.sql("""
                    INSERT INTO orders(pnr_code,customer_name,customer_phone,trip_id,user_id,total_price,status,original_seats,refund_amount,expires_at)
                    SELECT 'B2-TEST','Test','0900000000',?,id,300000,?,?,?,CURRENT_TIMESTAMP FROM users WHERE username='b2-test'
                    RETURNING id
                    """).params(trip, state, seats, refund).query(Long.class).single();
        }

        private void changeStatus(String next, int expected) throws Exception {
            mvc.perform(patch("/api/trips/{id}/status", trip).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"" + next + "\"}")).andExpect(status().is(expected));
        }

        private void edit(long busId, String destination, int expected) throws Exception {
            mvc.perform(put("/api/trips/{id}", trip).contentType(MediaType.APPLICATION_JSON)
                    .content(tripJson("B2", busId, "SGN", destination, date, "10:00:00")))
                    .andExpect(status().is(expected));
        }
    }

    private String tripJson(String code, long busId, String departure, String destination,
            String date, String time) {
        return """
                {"tripCode":"%s","busId":%d,"departure":"%s","destination":"%s",
                 "departureDate":"%s","departureTime":"%s","price":300000.00}
                """.formatted(code, busId, departure, destination, date, time);
    }
}
