package com.nhom.booking.order.service;

import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.order.dto.CustomerOrderRequest;
import com.nhom.booking.order.dto.OrderDTO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Giữ URL khách của Auth; dùng chung nghiệp vụ đơn/vé/hoàn tiền của Booking mới. */
@Service
@Transactional(readOnly = true)
public class CustomerOrderService {
    private final OrderService orders;

    public CustomerOrderService(OrderService orders) {
        this.orders = orders;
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
        orders.cancel(id, userId, null);
    }
}
