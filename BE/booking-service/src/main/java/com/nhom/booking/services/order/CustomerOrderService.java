package com.nhom.booking.services.order;

import com.nhom.booking.dtos.common.PageResponse;
import com.nhom.booking.dtos.order.CustomerOrderRequest;
import com.nhom.booking.dtos.order.OrderDTO;
import com.nhom.booking.exception.ResourceNotFoundException;
import com.nhom.booking.exception.InvalidStateException;
import com.nhom.booking.interfaces.order.IOrder;
import com.nhom.booking.mappers.OrderMapper;
import com.nhom.booking.repositories.OrderRepository;
import com.nhom.booking.repositories.TripRepository;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CustomerOrderService {
    private final OrderRepository orders;
    private final IOrder orderService;
    private final TripRepository trips;
    public CustomerOrderService(OrderRepository orders, IOrder orderService, TripRepository trips) {
        this.orders = orders;
        this.orderService = orderService;
        this.trips = trips;
    }

    public PageResponse<OrderDTO> list(long userId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new IllegalArgumentException("Phân trang không hợp lệ.");
        return PageResponse.from(orders.findByUserId(userId, PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "bookingDate", "id"))).map(OrderMapper::toDTO));
    }
    public OrderDTO get(long id, long userId) {
        return orders.findByIdAndUserId(id, userId).map(OrderMapper::toDTO).orElseThrow(CustomerOrderService::notFound);
    }
    @Transactional
    public OrderDTO create(long userId, CustomerOrderRequest request) { return orderService.create(request.forUser(userId)); }

    @Transactional
    public void cancel(long id, long userId) {
        // Khóa và kiểm chủ đơn trong cùng query, trước khi đọc trạng thái thanh toán.
        var order = orders.findOwnedForUpdate(id, userId).orElseThrow(CustomerOrderService::notFound);
        var trip = trips.findByIdForUpdate(order.getTrip().getId()).orElseThrow(CustomerOrderService::notFound);
        if (!"OPEN".equals(trip.getStatus()) || !trip.getDepartureDate().atTime(trip.getDepartureTime())
                .isAfter(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")))) {
            throw new InvalidStateException("Chỉ có thể tự hủy vé trước giờ xuất bến của chuyến đang mở bán.");
        }
        orderService.cancel(id);
    }
    private static ResourceNotFoundException notFound() { return new ResourceNotFoundException("Không tìm thấy đơn vé."); }
}
