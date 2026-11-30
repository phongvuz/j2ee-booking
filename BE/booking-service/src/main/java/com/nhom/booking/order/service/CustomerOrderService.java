package com.nhom.booking.order.service;

import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.common.exception.InvalidStateException;
import com.nhom.booking.common.exception.ResourceNotFoundException;
import com.nhom.booking.order.dto.CustomerOrderRequest;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.order.repository.OrderRepository;
import com.nhom.booking.trip.repository.TripRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Giữ URL khách của Auth; dùng chung nghiệp vụ đơn/vé/hoàn tiền của Booking mới. */
@Service
@Transactional(readOnly = true)
public class CustomerOrderService {
    private final OrderService orders;
    private final OrderRepository repository;
    private final TripRepository trips;
    private final Clock clock;

    public CustomerOrderService(OrderService orders, OrderRepository repository, TripRepository trips, Clock clock) {
        this.orders = orders;
        this.repository = repository;
        this.trips = trips;
        this.clock = clock;
    }

    public PageResponse<OrderDTO> list(long userId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new IllegalArgumentException("Phân trang không hợp lệ.");
        return orders.getOrders(null, page, size, userId);
    }

    public OrderDTO get(long id, long userId) { return orders.getById(id, userId); }

    @Transactional
    public OrderDTO create(long userId, CustomerOrderRequest request) {
        return orders.create(request.toOrderRequest(), userId, null);
    }

    @Transactional
    public void cancel(long id, long userId) {
        var order = repository.findByIdForUpdate(id).orElseThrow(CustomerOrderService::notFound);
        if (order.getUser() == null || !order.getUser().getId().equals(userId)) throw notFound();
        var trip = trips.findByIdForUpdate(order.getTrip().getId()).orElseThrow(CustomerOrderService::notFound);
        if (!trip.canBookAt(clock.instant(), clock.getZone())) {
            throw new InvalidStateException("Chỉ có thể tự hủy vé trước giờ xuất bến của chuyến đang mở bán.");
        }
        orders.cancel(id, userId, null);
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Không tìm thấy đơn vé.");
    }
}
