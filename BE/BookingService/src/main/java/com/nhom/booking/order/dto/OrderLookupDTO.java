package com.nhom.booking.order.dto;

import com.nhom.booking.order.entity.OrderStatus;

public record OrderLookupDTO(String pnrCode, OrderStatus status, OrderDTO details) {}
