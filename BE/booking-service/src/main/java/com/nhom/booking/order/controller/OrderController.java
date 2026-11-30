package com.nhom.booking.order.controller;

import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.common.dto.ApiResponse;
import com.nhom.booking.order.dto.OrderCreateRequest;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.order.dto.OrderFilters;
import com.nhom.booking.order.dto.OrderUpdateRequest;
import com.nhom.booking.payment.dto.RefundConfirmationRequest;
import com.nhom.booking.order.service.OrderService;
import com.nhom.booking.order.service.BookingLookupLimit;
import com.nhom.booking.order.service.BookingPhone;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final BookingLookupLimit lookupLimit;

    @GetMapping
    public ResponseEntity<PageResponse<OrderDTO>> getOrders(
            @Valid @ModelAttribute OrderFilters filters,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(orderService.getOrders(filters, page, size, null));
    }

    @GetMapping("/mine")
    public PageResponse<OrderDTO> getMyOrders(
            JwtAuthenticationToken session,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return orderService.getOrders(null, page, size, customerId(session));
    }

    // Công khai: tra cứu bằng PNR + SĐT
    @GetMapping("/search")
    public ResponseEntity<?> lookup(@RequestParam(defaultValue = "") String pnr,
                                    @RequestParam(defaultValue = "") String phone,
                                    HttpServletRequest request) {
        String normalizedPhone = BookingPhone.normalize(phone);
        if (normalizedPhone != null && !pnr.isBlank() && pnr.trim().length() <= 30) {
            int retryAfter = lookupLimit.retryAfter(normalizedPhone, request.getRemoteAddr());
            if (retryAfter > 0) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, Integer.toString(retryAfter))
                        .body(Map.of("status", 429, "error", "Too Many Requests",
                                "message", "Bạn tra cứu quá nhiều lần. Vui lòng thử lại sau."));
            }
        }
        return ResponseEntity.ok(orderService.lookup(pnr.trim(), normalizedPhone));
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderDTO> getOrderById(@PathVariable Long id, JwtAuthenticationToken session) {
        return ResponseEntity.ok(orderService.getById(id, customerId(session)));
    }

    @PostMapping
    public ResponseEntity<OrderDTO> createOrder(@Valid @RequestBody OrderCreateRequest request,
                                                JwtAuthenticationToken session) {
        Long ownerId = customerId(session);
        String staffSubject = staffSubject(session);
        if (session != null && ownerId == null && staffSubject == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản không có quyền đặt vé");
        }
        OrderDTO created = orderService.create(request, ownerId, staffSubject);
        return ResponseEntity.created(URI.create("/api/v1/orders/" + created.getId())).body(created);
    }

    @PutMapping("/{id}")
    public ResponseEntity<OrderDTO> updateOrder(@PathVariable Long id,
                                                @Valid @RequestBody OrderUpdateRequest request,
                                                JwtAuthenticationToken session) {
        return ResponseEntity.ok(orderService.update(id, request, staffSubject(session)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancelOrder(@PathVariable Long id, JwtAuthenticationToken session) {
        orderService.cancel(id, customerId(session), staffSubject(session));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/tickets/{ticketId}")
    public ApiResponse<OrderDTO> cancelTicket(@PathVariable Long id, @PathVariable Long ticketId,
                                               JwtAuthenticationToken session) {
        return new ApiResponse<>(200, orderService.cancelTicket(id, ticketId, staffSubject(session)));
    }

    @PostMapping("/{id}/tickets/{ticketId}/restore")
    public ApiResponse<OrderDTO> restoreTicket(@PathVariable Long id, @PathVariable Long ticketId,
                                                JwtAuthenticationToken session) {
        return new ApiResponse<>(200, orderService.restoreTicket(id, ticketId, staffSubject(session)));
    }

    @PutMapping("/{id}/tickets/{ticketId}/refunds/{cancellationId}")
    public ApiResponse<OrderDTO> confirmRefund(@PathVariable Long id, @PathVariable Long ticketId,
                                                @PathVariable Long cancellationId, @Valid @RequestBody RefundConfirmationRequest input,
                                                JwtAuthenticationToken session) {
        return new ApiResponse<>(200, orderService.confirmRefund(id, ticketId, cancellationId,
                input.method(), staffSubject(session)));
    }

    private Long customerId(JwtAuthenticationToken session) {
        return hasRole(session, "ROLE_CLIENT") ? Long.valueOf(session.getToken().getSubject()) : null;
    }

    private String staffSubject(JwtAuthenticationToken session) {
        return hasRole(session, "ROLE_STAFF") ? session.getToken().getSubject() : null;
    }

    private boolean hasRole(JwtAuthenticationToken session, String role) {
        return session != null && session.getAuthorities().stream().anyMatch(it -> role.equals(it.getAuthority()));
    }
}
