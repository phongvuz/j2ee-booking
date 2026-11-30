package com.nhom.booking.payment.service;

import com.nhom.booking.order.entity.Order;
import com.nhom.booking.order.entity.OrderSeat;
import com.nhom.booking.order.entity.OrderStatus;
import com.nhom.booking.payment.entity.TicketEmail;
import com.nhom.booking.payment.repository.TicketEmailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TicketEmailService {

    private static final Locale VIETNAMESE = Locale.forLanguageTag("vi-VN");
    private static final DateTimeFormatter DEPARTURE_TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/uuuu");

    private final TicketEmailRepository emails;

    // Cùng transaction với đơn và biên nhận. Lịch gửi chỉ thấy bản ghi sau commit.
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Order order, Instant now) {
        if (order.getCustomerEmail() == null) return;
        var paidTickets = order.getSeats().stream().filter(ticket -> ticket.getStatus() == OrderStatus.PAID).toList();
        String seats = paidTickets.stream()
                .map(OrderSeat::getSeatCode).sorted().collect(Collectors.joining(", "));
        BigDecimal amount = paidTickets.stream().map(OrderSeat::getUnitPrice).reduce(BigDecimal.ZERO, BigDecimal::add);
        var trip = order.getTrip();
        String departureTime = trip.getDepartureDate().atTime(trip.getDepartureTime()).format(DEPARTURE_TIME);
        String body = """
                Thanh toán thành công. Vui lòng xuất trình mã đặt chỗ khi lên xe.

                Mã đặt chỗ %s
                Tuyến %s đến %s
                Khởi hành %s (giờ Việt Nam)
                Ghế %s
                Đã thanh toán %s VND
                """.formatted(order.getPnrCode(), trip.getDeparture(), trip.getDestination(), departureTime,
                seats, NumberFormat.getNumberInstance(VIETNAMESE).format(amount));
        emails.save(new TicketEmail(order.getId(), order.getCustomerEmail(), order.getPnrCode(), seats, body, now));
    }
}
