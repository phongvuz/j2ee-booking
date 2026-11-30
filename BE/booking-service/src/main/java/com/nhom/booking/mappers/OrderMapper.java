package com.nhom.booking.mappers;

import com.nhom.booking.dtos.order.OrderDTO;
import com.nhom.booking.dtos.order.OrderDashboardStats;
import com.nhom.booking.dtos.order.TicketDTO;
import com.nhom.booking.entities.Order;
import com.nhom.booking.entities.OrderSeat;
import com.nhom.booking.entities.OrderStatus;
import com.nhom.booking.entities.TicketCancellation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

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
    OrderDTO toDTO(Order order);

    @Mapping(target = "tripId", source = "trip.id")
    @Mapping(target = "seatCount", expression = "java(order.getSeats().size())")
    OrderDashboardStats.RecentOrder toRecentOrder(Order order);

    TicketDTO toTicketDTO(OrderSeat ticket);

    TicketDTO.Cancellation toCancellationDTO(TicketCancellation cancellation);

    default List<String> seatCodes(List<OrderSeat> seats) {
        return seats.stream().filter(ticket -> ticket.getStatus() != OrderStatus.CANCELLED)
                .map(OrderSeat::getSeatCode).sorted().toList();
    }

    default List<TicketDTO> tickets(List<OrderSeat> seats) {
        return seats.stream().sorted(Comparator.comparing(OrderSeat::getSeatCode)).map(this::toTicketDTO).toList();
    }
}
