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

import java.time.Instant;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TicketEmailService {

    private final TicketEmailRepository emails;

    // Cùng transaction với đơn và biên nhận. Lịch gửi chỉ thấy bản ghi sau commit.
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Order order, Instant now) {
        if (order.getCustomerEmail() == null) return;
        String seats = order.getSeats().stream().filter(ticket -> ticket.getStatus() == OrderStatus.PAID)
                .map(OrderSeat::getSeatCode).sorted().collect(Collectors.joining(", "));
        emails.save(new TicketEmail(order.getId(), order.getCustomerEmail(), order.getPnrCode(), seats, now));
    }
}
