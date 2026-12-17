package TripService;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import TripService.bus.entity.Bus;
import TripService.bus.entity.BusStatus;
import TripService.bus.repository.BusRepository;
import TripService.config.TripTimeConfig;
import TripService.trip.entity.Trip;
import TripService.trip.entity.TripStatus;
import TripService.trip.repository.TripRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.context.annotation.Import(TripApiFixtures.class)
class PublicTripSearchTests {

    private static final LocalDate TODAY = LocalDate.of(2027, 2, 3);
    private static final String PUBLIC = "/api/public/trips";

    @TestConfiguration
    static class TestTime {
        @Bean
        @Primary
        Clock fixedClock() {
            // At 00:30 in Vietnam it is still February 2 in UTC.
            return Clock.fixed(Instant.parse("2027-02-02T17:30:00Z"), TripTimeConfig.VIETNAM);
        }
    }

    @Autowired private MockMvc mvc;
    @Autowired private BusRepository buses;
    @Autowired private TripRepository trips;

    @BeforeEach
    void clearTestData() {
        trips.deleteAllInBatch();
        buses.deleteAllInBatch();
    }

    @Test
    void listAndDetailOnlyShowBookableTripsAndCustomerFields() throws Exception {
        Bus active = bus("BUS-1", "Limousine", BusStatus.ACTIVE);
        long bookable = trip("OPEN", active, TODAY, "00:31", 5, true);
        long draft = trip("DRAFT", active, TODAY, "08:00", 5, false);
        long full = trip("FULL", active, TODAY, "09:00", 0, true);
        long past = trip("PAST", active, TODAY.minusDays(1), "23:59", 5, true);
        long now = trip("NOW", active, TODAY, "00:30", 5, true);
        long inactive = trip("BUS-OFF", bus("BUS-2", "Limousine", BusStatus.MAINTENANCE),
                TODAY, "13:00", 5, true);

        mvc.perform(get(PUBLIC)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].tripId").value(bookable));
        mvc.perform(get(PUBLIC + "/{id}", bookable)).andExpect(status().isOk())
                .andExpect(jsonPath("$.tripCode").value("OPEN"))
                .andExpect(jsonPath("$.priceVnd").value(120000))
                .andExpect(jsonPath("$.departsAt").value("2027-02-03T00:31:00+07:00"))
                .andExpect(jsonPath("$.availableSeats").value(5))
                .andExpect(jsonPath("$.bus.busId").value(active.getId()))
                .andExpect(jsonPath("$.bus.seatCount").value(22))
                .andExpect(jsonPath("$.bus.seatLayoutVersion").value("ABC_ROW_V1"))
                .andExpect(jsonPath("$.bus.plateNumber").doesNotExist())
                .andExpect(jsonPath("$.bus.status").doesNotExist());
        for (long hidden : new long[]{draft, full, past, now, inactive}) {
            mvc.perform(get(PUBLIC + "/{id}", hidden)).andExpect(status().isNotFound());
        }
    }

    @ParameterizedTest
    @CsvSource({"early,00:00", "morning,06:00", "afternoon,12:00", "night,18:00"})
    void eachBoundaryBelongsToOneTimeSlot(String slot, String expectedCode) throws Exception {
        Bus active = bus("BUS-1", "Standard", BusStatus.ACTIVE);
        for (String time : new String[]{"00:00", "06:00", "12:00", "18:00"}) {
            trip(time, active, TODAY.plusDays(1), time, 5, true);
        }
        mvc.perform(get(PUBLIC).param("times", slot).param("vehicles", "other"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].tripCode").value(expectedCode));
    }

    @Test
    void filtersApplyBeforeCountingAndPaging() throws Exception {
        Bus limo = bus("BUS-1", "Limousine 22 phòng", BusStatus.ACTIVE);
        Bus sleeper = bus("BUS-2", "Giường nằm 34 chỗ", BusStatus.ACTIVE);
        trip("A", limo, TODAY, "06:00", 5, true);
        trip("B", sleeper, TODAY, "18:00", 5, true);
        trip("C", sleeper, TODAY, "12:00", 5, true);
        trip("D", limo, TODAY.plusDays(1), "07:00", 5, true);
        trip("E", bus("BUS-3", "Ghế ngồi", BusStatus.ACTIVE), TODAY, "08:00", 5, true);

        mvc.perform(get(PUBLIC).param("from", "sgn").param("to", "Đà Lạt", " dlt ").param("date", TODAY.toString())
                        .param("times", "morning,night").param("vehicles", "limousine", "sleeper")
                        .param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].tripCode").value("B"));
        for (String param : new String[]{"from", "to"}) {
            mvc.perform(get(PUBLIC).param(param, "HAN")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(0));
        }
    }

    @ParameterizedTest
    @CsvSource({"date,2027-02-31", "times,late", "vehicles,unknown", "size,0"})
    void rejectsInvalidFilters(String name, String value) throws Exception {
        mvc.perform(get(PUBLIC).param(name, value)).andExpect(status().isBadRequest());
    }

    @Autowired private org.springframework.jdbc.core.simple.JdbcClient db;

    private Bus bus(String code, String type, BusStatus status) {
        return buses.save(new Bus(code, code, type, 22, status));
    }

    private long trip(String code, Bus bus, LocalDate date, String time, int seats, boolean open) {
        var trip = new Trip(code, bus, "SGN", "DLT", date, LocalTime.parse(time), new BigDecimal("120000"));
        if (open) {
            trip.assign(TestDriver.id(db), date.atTime(LocalTime.parse(time)).atZone(TripTimeConfig.VIETNAM)
                    .plusHours(2).toInstant());
            trip.changeStatus(TripStatus.OPEN);
        }
        long id = trips.saveAndFlush(trip).getId();
        db.sql("UPDATE trips SET empty_seats = ? WHERE id = ?").params(seats, id).update();
        return id;
    }
}
