package com.nhom.booking.order.dto;

import com.nhom.booking.order.entity.OrderStatus;
import com.nhom.booking.payment.entity.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public record OrderLookupDTO(String pnrCode, OrderStatus status, OrderDTO details, PublicDetails publicDetails) {
    public record PublicDetails(Long tripId, String tripCode, String departure, String destination,
                                LocalDate departureDate, LocalTime departureTime, LocalDateTime bookingDate,
                                List<String> seats, List<Ticket> tickets, BigDecimal totalPrice, BigDecimal refundDue) {
        public static PublicDetails from(OrderDTO order) {
            return new PublicDetails(order.getTripId(), order.getTripCode(), order.getDeparture(), order.getDestination(),
                    order.getDepartureDate(), order.getDepartureTime(), order.getBookingDate(), order.getSeats(),
                    order.getTickets().stream().map(ticket -> new Ticket(ticket.seatCode(), ticket.unitPrice(),
                            ticket.status(), ticket.paymentMethod())).toList(), order.getTotalPrice(), order.getRefundDue());
        }
    }

    public record Ticket(String seatCode, BigDecimal unitPrice, OrderStatus status, PaymentMethod paymentMethod) {}
}
