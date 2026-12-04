package TripService.trip.service.impl;

import TripService.bus.entity.Bus;
import TripService.bus.entity.BusStatus;
import TripService.bus.repository.BusRepository;
import TripService.common.dto.PageResponse;
import TripService.common.exception.BusinessConflictException;
import TripService.common.exception.InvalidRequestException;
import TripService.common.exception.ResourceNotFoundException;
import TripService.trip.dto.TripRequest;
import TripService.trip.dto.TripResponse;
import TripService.trip.entity.Trip;
import TripService.trip.entity.TripStatus;
import TripService.trip.repository.TripSalesRepository;
import TripService.trip.service.TripSales;
import TripService.trip.service.DispatchService;
import TripService.trip.service.BookingGuards;
import java.util.List;
import TripService.trip.mapper.TripMapper;
import TripService.trip.repository.TripRepository;
import TripService.trip.repository.TripSpecifications;
import TripService.trip.service.TripService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Clock;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TripServiceImpl implements TripService {

    private final TripRepository tripRepository;
    private final BusRepository busRepository;
    private final TripMapper tripMapper;
    private final Clock clock;
    private final TripSalesRepository salesRepository;
    private final DispatchService dispatch;
    private final BookingGuards guards;

    public TripServiceImpl(TripRepository tripRepository, BusRepository busRepository, TripMapper tripMapper,
            Clock clock, TripSalesRepository salesRepository, DispatchService dispatch, BookingGuards guards) {
        this.tripRepository = tripRepository;
        this.busRepository = busRepository;
        this.tripMapper = tripMapper;
        this.clock = clock;
        this.salesRepository = salesRepository;
        this.dispatch = dispatch;
        this.guards = guards;
    }

    @Override
    @Transactional
    public TripResponse create(TripRequest request) {
        validateRoute(request);
        if (tripRepository.existsByTripCode(request.tripCode())) {
            throw new BusinessConflictException("Trip code already exists.");
        }
        Bus bus = findActiveBusForUpdate(request.busId());
        if (tripRepository.existsByBusIdAndDepartureDateAndDepartureTime(
                bus.getId(), request.departureDate(), request.departureTime())) {
            throw new BusinessConflictException("This bus already has a trip at the requested departure time.");
        }
        Trip trip = tripMapper.toEntity(request, bus);
        trip.assign(request.driverId(), request.endsAt());
        dispatch.validate(trip, TripStatus.DRAFT);
        if (request.status() != null && request.status() != TripStatus.DRAFT) {
            if (request.status() != TripStatus.OPEN) {
                throw new BusinessConflictException("New trips can only be DRAFT or OPEN.");
            }
            applyStatus(trip, TripStatus.OPEN);
        }
        return tripMapper.toResponse(tripRepository.saveAndFlush(trip));
    }

    @Override
    public TripResponse getById(Long id) {
        Trip trip = tripRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Trip", id));
        salesRepository.applyCounts(List.of(trip));
        return tripMapper.toResponse(trip);
    }

    @Override
    @Transactional
    public TripResponse changeStatus(Long id, TripStatus next) {
        Trip trip = findForUpdate(id);
        salesRepository.applyCounts(List.of(trip));
        applyStatus(trip, next);
        return tripMapper.toResponse(trip);
    }

    private void applyStatus(Trip trip, TripStatus next) {
        dispatch.validate(trip, next);
        if (trip.getStatus() == next) return;
        trip.requireTransition(next);
        LocalDateTime departure = LocalDateTime.of(trip.getDepartureDate(), trip.getDepartureTime());
        LocalDateTime now = LocalDateTime.now(clock);
        switch (next) {
            case DRAFT, CANCELLED -> sales(trip).requireClosable();
            case CANCELLING -> salesRepository.releaseHolds(trip.getId());
            case OPEN -> {
                findActiveBusForUpdate(trip.getBus().getId());
                if (!departure.isAfter(now) || trip.getEmptySeats() <= 0) {
                    throw new BusinessConflictException("Only future trips with available seats can open for sale.");
                }
            }
            case DEPARTED, COMPLETED -> {
                if (departure.isAfter(now)) throw new BusinessConflictException("Departure time has not arrived.");
            }
        }
        trip.changeStatus(next);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void confirmRefund(long id, long orderId, String reference, String actor) {
        if (!tripRepository.existsById(id)) throw new ResourceNotFoundException("Trip", id);
        salesRepository.confirmRefund(id, orderId, reference, actor);
    }

    @Override
    public PageResponse<TripResponse> search(String departure, String destination, LocalDate date,
            Long busId, int page, int size, String keyword) {
        var pageable = PageRequest.of(page, size, Sort.by("departureDate", "departureTime", "id"));
        var result = tripRepository.findAll(TripSpecifications.search(departure, destination, date, busId)
                .and(TripSpecifications.keyword(keyword)), pageable);
        salesRepository.applyCounts(result.getContent());
        return PageResponse.from(result.map(tripMapper::toResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<String> locations() {
        return tripRepository.locations();
    }

    @Override
    @Transactional(readOnly = true)
    public TripTotals totals() {
        long total = 0;
        long booked = 0;
        double occupancy = 0;
        for (int page = 0; ; page++) {
            var batch = tripRepository.findAll((trip, query, cb) -> cb.conjunction(),
                    PageRequest.of(page, 200, Sort.by("id")));
            salesRepository.applyCounts(batch.getContent());
            for (Trip trip : batch) {
                int capacity = trip.getBus().getSeatCount();
                int occupied = capacity - trip.getEmptySeats();
                total++;
                booked += occupied;
                occupancy += occupied * 100.0 / capacity;
            }
            if (!batch.hasNext()) break;
        }
        long departingToday = tripRepository.countByDepartureDateAndStatusIn(LocalDate.now(clock),
                List.of(TripStatus.OPEN, TripStatus.DEPARTED));
        return new TripTotals(total, departingToday, booked, total == 0 ? 0 : occupancy / total);
    }

    @Override
    @Transactional
    public TripResponse update(Long id, TripRequest request) {
        Trip trip = findForUpdate(id);
        salesRepository.applyCounts(List.of(trip));
        validateRoute(request);
        if (tripRepository.existsByTripCodeAndIdNot(request.tripCode(), id)) {
            throw new BusinessConflictException("Trip code already exists.");
        }
        boolean changingBus = !trip.getBus().getId().equals(request.busId());
        boolean changingTime = !trip.getDepartureDate().equals(request.departureDate())
                || !trip.getDepartureTime().equals(request.departureTime());
        if (changingTime && !request.departureDate().atTime(request.departureTime()).isAfter(LocalDateTime.now(clock))) {
            throw new BusinessConflictException("Choose a future departure time.");
        }
        boolean changingRoute = !trip.getDeparture().equals(request.departure())
                || !trip.getDestination().equals(request.destination())
                || changingTime;
        Bus bus = changingBus ? findActiveBusForUpdate(request.busId()) : trip.getBus();
        if (changingBus || changingRoute) {
            if (trip.getStatus().locksItinerary()) {
                throw new BusinessConflictException("This trip's itinerary and bus are final.");
            }
            // Serialize schedule changes for the same bus, including a change of time only.
            if (!changingBus) findActiveBusForUpdate(request.busId());
            TripSales sales = sales(trip);
            if (sales.hasHolds()) throw new BusinessConflictException("Seats are currently held on this trip.");
            if (changingRoute && sales.hasActiveTickets()) {
                throw new BusinessConflictException("Cannot change the route or departure time with active tickets.");
            }
            if (changingBus) sales.requireCompatibleBus(trip, bus);
        }
        if (tripRepository.existsByBusIdAndDepartureDateAndDepartureTimeAndIdNot(
                bus.getId(), request.departureDate(), request.departureTime(), id)) {
            throw new BusinessConflictException("This bus already has a trip at the requested departure time.");
        }
        tripMapper.updateEntity(request, bus, trip);
        Long driver = request.driverId() == null ? trip.getDriverId() : request.driverId();
        var finish = request.endsAt() == null ? trip.getEndsAt() : request.endsAt();
        if (trip.getStatus().locksItinerary() && (!java.util.Objects.equals(driver, trip.getDriverId())
                || !java.util.Objects.equals(finish, trip.getEndsAt()))) {
            throw new BusinessConflictException("Phân công của chuyến này đã chốt.");
        }
        trip.assign(driver, finish);
        applyStatus(trip, request.status() == null ? trip.getStatus() : request.status());
        return tripMapper.toResponse(tripRepository.saveAndFlush(trip));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        Trip trip = findForUpdate(id);
        if (trip.getStatus() == TripStatus.DEPARTED || trip.getStatus() == TripStatus.COMPLETED || trip.getStatus() == TripStatus.CANCELLING) {
            throw new BusinessConflictException("Không thể xóa chuyến đang chạy, đã hoàn thành hoặc đang xử lý hủy.");
        }
        TripSales sales = sales(trip);
        if (sales.hasHistory() || sales.hasHolds()) {
            throw new BusinessConflictException("Cannot delete a trip with ticket history or held seats.");
        }
        tripRepository.delete(trip);
        tripRepository.flush();
    }

    private Trip findForUpdate(Long id) {
        Trip trip = tripRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Trip", id));
        guards.requireIdle(id);
        return trip;
    }

    private Bus findActiveBusForUpdate(Long id) {
        Bus bus = busRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bus", id));
        if (bus.getStatus() != BusStatus.ACTIVE) {
            throw new BusinessConflictException("Only active buses can be assigned to trips.");
        }
        return bus;
    }

    private void validateRoute(TripRequest request) {
        if (request.departure().equalsIgnoreCase(request.destination())) {
            throw new InvalidRequestException("Departure and destination must be different.");
        }
    }

    private TripSales sales(Trip trip) {
        return salesRepository.sales(trip.getId());
    }
}
