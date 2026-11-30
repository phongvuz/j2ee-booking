package com.nhom.booking.mappers;

import com.nhom.booking.dtos.order.OrderDTO;
import com.nhom.booking.entities.Order;
import com.nhom.booking.entities.OrderSeat;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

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
    OrderDTO toDTO(Order order);

    default List<String> seatCodes(List<OrderSeat> seats) {
        return seats.stream().map(OrderSeat::getSeatCode).sorted().toList();
    }
}
