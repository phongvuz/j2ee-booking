package com.nhom.booking.order.service.impl;

import com.nhom.booking.trip.dto.BookedSeatsDTO;
import com.nhom.booking.order.dto.OrderCreateRequest;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.order.entity.Order;
import com.nhom.booking.order.entity.OrderSeat;
import com.nhom.booking.order.entity.OrderStatus;
import com.nhom.booking.payment.entity.PaymentMethod;
import com.nhom.booking.trip.entity.Trip;
import com.nhom.booking.order.entity.User;
import com.nhom.booking.common.exception.DuplicateResourceException;
import com.nhom.booking.common.exception.InvalidStateException;
import com.nhom.booking.common.exception.ResourceNotFoundException;
import com.nhom.booking.order.mapper.OrderMapper;
import com.nhom.booking.order.repository.OrderRepository;
import com.nhom.booking.order.repository.OrderSeatRepository;
import com.nhom.booking.trip.repository.TripRepository;
import com.nhom.booking.trip.repository.SeatHoldRepository;
import com.nhom.booking.order.service.PnrGenerator;
import com.nhom.booking.order.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderSeatRepository orderSeatRepository;
    @Mock
    private TripRepository tripRepository;
    @Mock
    private SeatHoldRepository seatHoldRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PnrGenerator pnrGenerator;
    @Spy
    private Clock clock = Clock.system(ZoneId.of("Asia/Ho_Chi_Minh"));
    @Spy
    private OrderMapper orderMapper = Mappers.getMapper(OrderMapper.class);

    @InjectMocks
    private OrderServiceImpl orderService;

    private User user;
    private Trip trip;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(2L);
        user.setUsername("client01");
        user.setRole("CLIENT");

        trip = new Trip();
        trip.setId(1L);
        trip.setBusId(1L);
        trip.setStatus("OPEN");
        trip.setTripCode("VN01");
        trip.setDeparture("SGN");
        trip.setDestination("DLT");
        trip.setDepartureDate(LocalDate.now().plusDays(3));
        trip.setDepartureTime(LocalTime.of(21, 0));
        trip.setPrice(new BigDecimal("300000.00"));
        trip.setEmptySeats(20);
    }

    private OrderCreateRequest createRequest(String... seats) {
        OrderCreateRequest request = new OrderCreateRequest();
        request.setTripId(1L);
        request.setCustomerName("Nguyễn Văn A");
        request.setCustomerPhone("0901112223");
        request.setSeats(List.of(seats));
        return request;
    }

    private Order existingOrder(Long id, OrderStatus status, String... seatCodes) {
        Order order = new Order();
        order.setId(id);
        order.setPnrCode("NHAXE-TEST01");
        order.setCustomerName("Nguyễn Văn A");
        order.setCustomerPhone("0901112223");
        order.setTrip(trip);
        order.setUser(user);
        order.setTotalPrice(new BigDecimal("600000.00"));
        order.setStatus(status);
        order.setExpiresAt(clock.instant().minusSeconds(60));
        for (String code : seatCodes) {
            OrderSeat seat = new OrderSeat();
            seat.setId((long) order.getSeats().size() + 1);
            seat.setOrder(order);
            seat.setTripId(trip.getId());
            seat.setSeatCode(code);
            seat.setStatus(status);
            seat.setUnitPrice(trip.getPrice());
            order.getSeats().add(seat);
        }
        return order;
    }

    // ---------------- ĐẶT VÉ ----------------

    @Test
    void createShouldCalculatePriceTakeSeatsAndStartPending() {
        when(userRepository.findById(2L)).thenReturn(Optional.of(user));
        when(tripRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(trip));
        when(orderSeatRepository.findTakenSeatCodes(eq(1L), anyCollection())).thenReturn(List.of());
        when(pnrGenerator.generate()).thenReturn("NHAXE-ABC123");
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(invocation -> {
            Order saved = invocation.getArgument(0);
            saved.setId(10L);
            return saved;
        });

        OrderDTO dto = orderService.create(createRequest("1B1", "1B2"), 2L, null);

        assertEquals(10L, dto.getId());
        assertEquals("NHAXE-ABC123", dto.getPnrCode());
        assertEquals(OrderStatus.PENDING, dto.getStatus());
        assertEquals(2L, dto.getUserId());
        assertEquals(0, new BigDecimal("600000.00").compareTo(dto.getTotalPrice()));
        assertEquals(List.of("1B1", "1B2"), dto.getSeats());
        assertEquals(18, trip.getEmptySeats());
    }

    @Test
    void guestOrderShouldKeepPhoneWithoutLinkingAnAccount() {
        when(tripRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(trip));
        when(pnrGenerator.generate()).thenReturn("NHAXE-GUEST");
        OrderCreateRequest request = createRequest("1B1");
        request.setCustomerPhone("+84901112223");

        OrderDTO dto = orderService.create(request, null, null);

        assertEquals("0901112223", dto.getCustomerPhone());
        assertEquals(null, dto.getUserId());
        verifyNoInteractions(userRepository);
    }

    @Test
    void customerCannotReadOrCancelAnotherOrderOrGuestOrder() {
        Order order = existingOrder(5L, OrderStatus.PENDING, "1A1");
        when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(order));

        assertThrows(ResourceNotFoundException.class, () -> orderService.getById(5L, 3L));
        assertThrows(ResourceNotFoundException.class, () -> orderService.cancel(5L, 3L, null));
        order.setUser(null);
        assertThrows(ResourceNotFoundException.class, () -> orderService.getById(5L, 2L));
        assertEquals(OrderStatus.PENDING, order.getStatus());
        verifyNoInteractions(tripRepository);
    }

    @Test
    void lookupRequiresBothValuesAndReturnsSameErrorForBothMismatches() {
        Order order = existingOrder(5L, OrderStatus.PENDING, "1A1");
        when(orderRepository.findByPnrCodeIgnoreCaseAndCustomerPhone("NHAXE-TEST01", "0901112223"))
                .thenReturn(Optional.of(order));
        OrderDTO result = orderService.lookup("NHAXE-TEST01", "+84901112223");
        assertEquals(5L, result.getId());
        assertEquals(null, result.getUserId());
        var wrongPhone = assertThrows(ResourceNotFoundException.class,
                () -> orderService.lookup("NHAXE-TEST01", "0901112224"));
        var wrongPnr = assertThrows(ResourceNotFoundException.class,
                () -> orderService.lookup("NHAXE-WRONG", "0901112223"));
        assertEquals(wrongPnr.getMessage(), wrongPhone.getMessage());
    }

    @Test
    void createShouldFailWhenSeatAlreadyTaken() {
        when(userRepository.findById(2L)).thenReturn(Optional.of(user));
        when(tripRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(trip));
        when(orderSeatRepository.findTakenSeatCodes(eq(1L), anyCollection())).thenReturn(List.of("1B1"));

        assertThrows(DuplicateResourceException.class,
                () -> orderService.create(createRequest("1B1", "1B2"), 2L, null));

        verify(orderRepository, never()).saveAndFlush(any());
        assertEquals(20, trip.getEmptySeats());
    }

    @Test
    void createShouldFailWhenRequestHasDuplicateSeats() {
        assertThrows(IllegalArgumentException.class,
                () -> orderService.create(createRequest("1B1", "1B1"), 2L, null));

        verifyNoInteractions(orderRepository, tripRepository, userRepository);
    }

    @Test
    void createShouldFailWhenNotEnoughEmptySeats() {
        trip.setEmptySeats(1);
        when(userRepository.findById(2L)).thenReturn(Optional.of(user));
        when(tripRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(trip));

        assertThrows(IllegalArgumentException.class,
                () -> orderService.create(createRequest("1B1", "1B2"), 2L, null));

        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void createShouldFailWhenTripAlreadyDeparted() {
        trip.setDepartureDate(LocalDate.now().minusDays(1));
        when(userRepository.findById(2L)).thenReturn(Optional.of(user));
        when(tripRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(trip));

        assertThrows(IllegalArgumentException.class,
                () -> orderService.create(createRequest("1B1"), 2L, null));

        verify(orderRepository, never()).saveAndFlush(any());
    }

    // ---------------- HỦY ----------------

    @Test
    void cancelShouldReleaseSeatsAndRestoreEmptySeats() {
        trip.setEmptySeats(18);
        Order order = existingOrder(5L, OrderStatus.PAID, "1A1", "1A2");
        when(orderRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(order));
        when(tripRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(trip));

        orderService.cancel(5L, 2L, null);

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertTrue(order.getSeats().stream().allMatch(ticket -> ticket.getStatus() == OrderStatus.CANCELLED));
        assertEquals(2, order.getSeats().size());
        assertEquals(20, trip.getEmptySeats());
    }

    @Test
    void cancelShouldFailWhenAlreadyCancelled() {
        Order order = existingOrder(5L, OrderStatus.CANCELLED);
        when(orderRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(order));

        assertThrows(InvalidStateException.class, () -> orderService.cancel(5L, 2L, null));
        verifyNoInteractions(tripRepository);
    }

    @Test
    void partialCancellationKeepsOtherSeatAndRefundedTicketCanBeRestoredAsPending() {
        trip.setEmptySeats(18);
        Order order = existingOrder(5L, OrderStatus.PAID, "1A1", "1A2");
        order.setExpiresAt(clock.instant().plusSeconds(60));
        var ticket = order.getSeats().get(0);
        ticket.markPaid(PaymentMethod.CASH, clock.instant().minusSeconds(1));
        var firstSale = ticket.getFirstSoldAt();
        when(orderRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(order));
        when(tripRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(trip));

        var partial = orderService.cancelTicket(5L, 1L, "staff");
        assertEquals(OrderStatus.PAID, partial.getStatus());
        assertEquals(List.of("1A2"), partial.getSeats());
        assertEquals(19, trip.getEmptySeats());
        var cancellation = ticket.latestCancellation();
        assertTrue(cancellation.isRefundDue());
        cancellation.confirmRefund(PaymentMethod.CASH, clock.instant(), "staff");

        var restored = orderService.restoreTicket(5L, 1L, "staff");
        assertEquals(OrderStatus.PENDING, restored.getStatus());
        assertEquals(List.of("1A1", "1A2"), restored.getSeats());
        assertEquals(18, trip.getEmptySeats());
        assertEquals(firstSale, ticket.getFirstSoldAt());
        assertEquals(OrderStatus.PAID, order.getSeats().get(1).getStatus());
    }

    // ---------------- TỰ HỦY QUÁ HẠN ----------------

    @Test
    void expireShouldCancelPendingOrder() {
        trip.setEmptySeats(19);
        Order order = existingOrder(7L, OrderStatus.PENDING, "2B3");
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(order));
        when(tripRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(trip));

        orderService.expireOrder(7L);

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals(20, trip.getEmptySeats());
    }

    @Test
    void expireShouldSkipOrderThatWasPaidInTheMeantime() {
        Order order = existingOrder(7L, OrderStatus.PAID, "2B3");
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(order));

        orderService.expireOrder(7L);

        assertEquals(OrderStatus.PAID, order.getStatus());
        verifyNoInteractions(tripRepository);
    }

    @Test
    void expireShouldSkipPendingOrderBeforeItsDeadline() {
        Order order = existingOrder(7L, OrderStatus.PENDING, "2B3");
        order.setExpiresAt(clock.instant().plusSeconds(60));
        when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(order));

        orderService.expireOrder(7L);

        assertEquals(OrderStatus.PENDING, order.getStatus());
        verifyNoInteractions(tripRepository);
    }

    // ---------------- GHẾ ĐÃ ĐẶT ----------------

    @Test
    void getBookedSeatsShouldReturnSeatsOfTheTrip() {
        Trip trip = new Trip();
        trip.setEmptySeats(20);
        when(tripRepository.findById(3L)).thenReturn(Optional.of(trip));
        when(orderSeatRepository.findSeatCodesByTripId(3L)).thenReturn(List.of("1A1", "2B3"));

        BookedSeatsDTO dto = orderService.getBookedSeats(3L);

        assertEquals(3L, dto.getTripId());
        assertEquals(20, dto.getAvailableSeats());
        assertEquals(List.of("1A1", "2B3"), dto.getBookedSeats());
    }

    @Test
    void getBookedSeatsShouldFailWhenTripDoesNotExist() {

        assertThrows(ResourceNotFoundException.class, () -> orderService.getBookedSeats(99L));
        verifyNoInteractions(orderSeatRepository);
    }
}
