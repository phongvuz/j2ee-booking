package com.nhom.booking.payment.service;

import com.nhom.booking.payment.dto.CheckoutRequest;
import com.nhom.booking.payment.dto.VnpayIpnResponse;
import com.nhom.booking.order.entity.Order;
import com.nhom.booking.order.entity.OrderSeat;
import com.nhom.booking.order.entity.OrderStatus;
import com.nhom.booking.payment.entity.PaymentMethod;
import com.nhom.booking.payment.entity.PaymentReceipt;
import com.nhom.booking.payment.entity.VnpayAttempt;
import com.nhom.booking.trip.entity.Trip;
import com.nhom.booking.trip.repository.TripRepository;
import com.nhom.booking.order.service.OrderService;
import com.nhom.booking.order.mapper.OrderMapper;
import com.nhom.booking.order.repository.OrderRepository;
import com.nhom.booking.payment.repository.PaymentReceiptRepository;
import com.nhom.booking.payment.repository.VnpayAttemptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.util.LinkedMultiValueMap;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentServiceTest {

    private static final String REFERENCE = "aa".repeat(16);
    private static final long AMOUNT = 30_000_000L;
    private static final Instant NOW = Instant.parse("2026-11-20T04:00:00Z");

    private final OrderRepository orders = mock(OrderRepository.class);
    private final VnpayAttemptRepository attempts = mock(VnpayAttemptRepository.class);
    private final PaymentReceiptRepository receipts = mock(PaymentReceiptRepository.class);
    private final VnpayGateway gateway = mock(VnpayGateway.class);
    private final TicketEmailService emails = mock(TicketEmailService.class);
    private final OrderService orderService = mock(OrderService.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final PaymentService service = new PaymentService(orders, attempts, receipts, gateway, emails,
            orderService, Mappers.getMapper(OrderMapper.class), Clock.fixed(NOW, ZoneId.of("Asia/Ho_Chi_Minh")), trips);
    private final Order order = new Order();
    private final LinkedMultiValueMap<String, String> ipn = new LinkedMultiValueMap<>();

    @BeforeEach
    void setUp() {
        order.setId(1L);
        order.setPnrCode("NHAXE-TEST");
        order.setStatus(OrderStatus.PENDING);
        order.setTotalPrice(new BigDecimal("300000.00"));
        order.setExpiresAt(NOW.plusSeconds(60));
        var trip = new Trip();
        trip.setId(5L);
        trip.setStatus("OPEN");
        trip.setDepartureDate(LocalDate.of(2026, 11, 20));
        trip.setDepartureTime(LocalTime.of(13, 0));
        order.setTrip(trip);
        when(trips.findByIdForUpdate(5L)).thenReturn(Optional.of(trip));
        var seat = new OrderSeat();
        seat.setSeatCode("1A1");
        seat.setUnitPrice(order.getTotalPrice());
        order.getSeats().add(seat);
    }

    @Test
    void checkoutUsesStoredPriceAndDeadlineAndSavesCustomerEmail() {
        when(orders.findByLookupForUpdate(order.getPnrCode(), "0901234567")).thenReturn(Optional.of(order));
        when(gateway.checkoutUrl(any(), eq(order.getPnrCode()), eq("127.0.0.1"), eq(NOW))).thenAnswer(call -> {
            VnpayAttempt attempt = call.getArgument(0);
            assertEquals(AMOUNT, attempt.getAmount());
            assertEquals(order.getExpiresAt(), attempt.getExpiresAt());
            return "https://sandbox.vnpayment.vn/payment";
        });

        var result = service.startCheckout(new CheckoutRequest("nhaxe-test", "+84901234567", "guest@example.com"),
                "0901234567", "127.0.0.1");
        assertEquals(order.getExpiresAt(), result.expiresAt());
        assertEquals("guest@example.com", order.getCustomerEmail());
        assertEquals(OrderStatus.PENDING, order.getStatus());
        verify(attempts).save(any(VnpayAttempt.class));
        verifyNoInteractions(emails);
    }

    @Test
    void badSignatureAmountOrFailedTransactionDoesNotChangeOrder() {
        when(gateway.verify(ipn)).thenReturn(Map.of());
        assertEquals(VnpayIpnResponse.INVALID_SIGNATURE, service.receiveIpn(ipn));
        verifyNoInteractions(attempts, orders);

        useCallback("1", "00", "00");
        assertEquals(VnpayIpnResponse.AMOUNT_MISMATCH, service.receiveIpn(ipn));
        useCallback(Long.toString(AMOUNT), "00", "02");
        assertEquals(VnpayIpnResponse.ACCEPTED, service.receiveIpn(ipn));
        assertEquals(OrderStatus.PENDING, order.getStatus());
        verifyNoInteractions(receipts, emails);
    }

    @Test
    void successfulIpnConfirmsOnceAndQueuesOneEmail() {
        useCallback(Long.toString(AMOUNT), "00", "00");
        when(receipts.insertVnpay(eq("VNP-12345"), eq(1L), eq(REFERENCE), eq(AMOUNT), any(), eq(NOW), eq(NOW)))
                .thenReturn(1, 0);
        assertEquals(VnpayIpnResponse.ACCEPTED, service.receiveIpn(ipn));
        assertEquals(OrderStatus.PAID, order.getStatus());
        assertEquals(VnpayIpnResponse.DUPLICATE, service.receiveIpn(ipn));
        verify(emails).enqueue(order, NOW);
    }

    @Test
    void expiredIpnIsRecordedForReviewAndReleasesSeats() {
        order.setExpiresAt(NOW);
        useCallback(Long.toString(AMOUNT), "00", "00");
        when(receipts.insertVnpay("VNP-12345", 1L, REFERENCE, AMOUNT, "REVIEW", NOW, NOW)).thenReturn(1);
        assertEquals(VnpayIpnResponse.ACCEPTED, service.receiveIpn(ipn));
        verify(orderService).expireOrder(1L);
        verifyNoInteractions(emails);
    }

    @Test
    void validIpnForAnOlderTicketListIsKeptForReview() {
        order.setPaymentRevision(1);
        useCallback(Long.toString(AMOUNT), "00", "00");
        when(receipts.insertVnpay("VNP-12345", 1L, REFERENCE, AMOUNT, "REVIEW", NOW, NOW)).thenReturn(1);

        assertEquals(VnpayIpnResponse.ACCEPTED, service.receiveIpn(ipn));
        assertEquals(OrderStatus.PENDING, order.getStatus());
        verifyNoInteractions(orderService, emails);
    }

    @Test
    void counterPaymentStoresReceiptAndStaff() {
        when(orders.findByIdForUpdate(1L)).thenReturn(Optional.of(order));
        assertThrows(IllegalArgumentException.class, () -> service.recordCounterPayment(1L, PaymentMethod.VNPAY, "staff-5"));
        var dto = service.recordCounterPayment(1L, PaymentMethod.CASH, "staff-5");
        assertEquals(OrderStatus.PAID, dto.getStatus());
        assertEquals("staff-5", order.getProcessedBy());
        verify(receipts).save(any(PaymentReceipt.class));
    }

    private void useCallback(String amount, String responseCode, String transactionStatus) {
        when(gateway.verify(ipn)).thenReturn(Map.of("vnp_TxnRef", REFERENCE, "vnp_Amount", amount,
                "vnp_ResponseCode", responseCode, "vnp_TransactionStatus", transactionStatus,
                "vnp_TransactionNo", "12345", "vnp_PayDate", "20261120110000"));
        when(attempts.findById(REFERENCE)).thenReturn(Optional.of(new VnpayAttempt(REFERENCE, 1L, AMOUNT, order.getExpiresAt(), 0)));
        when(orders.findByIdForUpdate(1L)).thenReturn(Optional.of(order));
    }
}
