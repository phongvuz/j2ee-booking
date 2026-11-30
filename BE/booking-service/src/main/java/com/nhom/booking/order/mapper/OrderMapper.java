package com.nhom.booking.order.mapper;

import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.order.dto.OrderDashboardStats;
import com.nhom.booking.order.dto.TicketDTO;
import com.nhom.booking.order.entity.Order;
import com.nhom.booking.order.entity.OrderSeat;
import com.nhom.booking.order.entity.OrderStatus;
import com.nhom.booking.order.entity.TicketCancellation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

@Mapper(componentModel = "spring")
public interface OrderMapper {

    @Mapping(target = "userId", source = "user.id")
    @Mapping(target = "tripId", source = "trip.id")
    @Mapping(target = "tripCode", source = "trip.tripCode")
    @Mapping(target = "departure", source = "trip.departure")
    @Mapping(target = "destination", source = "trip.destination")
    @Mapping(target = "departureDate", source = "trip.departureDate")
    @Mapping(target = "departureTime", source = "trip.departureTime")
    @Mapping(target = "tickets", source = "seats")
    @Mapping(target = "refundDue", expression = "java(refundDue(order))")
    OrderDTO toDTO(Order order);

    @Mapping(target = "tripId", source = "trip.id")
    @Mapping(target = "seatCount", expression = "java(order.getSeats().size())")
    OrderDashboardStats.RecentOrder toRecentOrder(Order order);

    TicketDTO toTicketDTO(OrderSeat ticket);

    TicketDTO.Cancellation toCancellationDTO(TicketCancellation cancellation);

    default BigDecimal refundDue(Order order) {
        var cancellations = order.getSeats().stream().flatMap(ticket -> ticket.getCancellations().stream()).toList();
        if (cancellations.isEmpty() && order.getRefundReference() == null && order.getRefundAmount() != null) {
            return order.getRefundAmount();
        }
        return cancellations.stream().filter(TicketCancellation::isRefundDue)
                .map(TicketCancellation::getRefundAmountVnd).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    default List<String> seatCodes(List<OrderSeat> seats) {
        return seats.stream().filter(ticket -> ticket.getStatus() != OrderStatus.CANCELLED)
                .map(OrderSeat::getSeatCode).sorted().toList();
    }

    default List<TicketDTO> tickets(List<OrderSeat> seats) {
        return seats.stream().sorted(Comparator.comparing(OrderSeat::getSeatCode)).map(this::toTicketDTO).toList();
    }
}
