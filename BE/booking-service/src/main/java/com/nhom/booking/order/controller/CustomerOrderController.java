package com.nhom.booking.order.controller;

import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.order.dto.CustomerOrderRequest;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.order.service.CustomerOrderService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/customer/orders")
public class CustomerOrderController {
    private final CustomerOrderService orders;
    public CustomerOrderController(CustomerOrderService orders) { this.orders = orders; }
    @GetMapping
    public PageResponse<OrderDTO> list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return orders.list(userId(jwt), page, size);
    }
    @GetMapping("/{id}")
    public OrderDTO get(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) { return orders.get(id, userId(jwt)); }
    @PostMapping
    public ResponseEntity<OrderDTO> create(@Valid @RequestBody CustomerOrderRequest request, @AuthenticationPrincipal Jwt jwt) {
        OrderDTO created = orders.create(userId(jwt), request);
        return ResponseEntity.created(URI.create("/api/v1/customer/orders/" + created.getId())).body(created);
    }
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) { orders.cancel(id, userId(jwt)); }

    private long userId(Jwt jwt) {
        try {
            long id = Long.parseLong(jwt.getSubject());
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException failure) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "JWT không có userId hợp lệ.");
        }
    }
}
