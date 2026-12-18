package com.nhom.booking.order.controller;

import com.nhom.booking.config.SecurityConfig;
import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.order.dto.OrderCreateRequest;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.order.dto.OrderDashboardStats;
import com.nhom.booking.order.dto.OrderFilters;
import com.nhom.booking.order.dto.OrderLookupDTO;
import com.nhom.booking.order.dto.OrderUpdateRequest;
import com.nhom.booking.payment.dto.VnpayIpnResponse;
import com.nhom.booking.payment.entity.PaymentMethod;
import com.nhom.booking.order.entity.OrderStatus;
import com.nhom.booking.common.exception.DuplicateResourceException;
import com.nhom.booking.common.exception.ResourceNotFoundException;
import com.nhom.booking.order.service.OrderService;
import com.nhom.booking.payment.controller.PaymentController;
import com.nhom.booking.order.service.BookingLookupLimit;
import com.nhom.booking.order.service.OrderDashboardService;
import com.nhom.booking.payment.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({OrderController.class, PaymentController.class, OrderDashboardController.class})
@Import({SecurityConfig.class, BookingLookupLimit.class})
class OrderControllerTest {

    private static final String CLIENT = "Bearer client-token";
    private static final String STAFF = "Bearer staff-token";
    private static final String ADMIN = "Bearer admin-token";
    private static final String VALID_CREATE_BODY = """
            {
              "tripId": 1,
              "customerName": "Nguyễn Văn A",
              "customerPhone": "0901112223",
              "seats": ["1B1", "1B2"]
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;
    @MockitoBean
    private PaymentService paymentService;
    @MockitoBean
    private OrderDashboardService dashboard;
    @MockitoBean
    private JwtDecoder decoder;

    @org.junit.jupiter.api.BeforeEach
    void sessions() {
        when(decoder.decode("client-token")).thenReturn(jwt("client-token", "CLIENT", "2"));
        when(decoder.decode("staff-token")).thenReturn(jwt("staff-token", "STAFF", "employee-5"));
        when(decoder.decode("admin-token")).thenReturn(jwt("admin-token", "ADMIN", "admin-1"));
        when(decoder.decode("invalid")).thenThrow(new BadJwtException("Invalid token"));
    }

    private Jwt jwt(String token, String role, String subject) {
        return Jwt.withTokenValue(token).header("alg", "RS256").subject(subject).claim("role", role).build();
    }

    // ---------------- ĐỌC ----------------

    @Test
    void shouldGetOrderById() throws Exception {
        OrderDTO dto = new OrderDTO();
        dto.setId(1L);
        dto.setPnrCode("NHAXE-1A2B3C");
        when(orderService.getById(1L, 2L)).thenReturn(dto);

        mockMvc.perform(get("/api/v1/orders/1").header(HttpHeaders.AUTHORIZATION, CLIENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.pnrCode").value("NHAXE-1A2B3C"));
    }

    @Test
    void shouldReturn404WhenOrderNotFound() throws Exception {
        when(orderService.getById(99L, 2L)).thenThrow(new ResourceNotFoundException("Không tìm thấy đơn hàng"));

        mockMvc.perform(get("/api/v1/orders/99").header(HttpHeaders.AUTHORIZATION, CLIENT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Không tìm thấy đơn hàng"));
    }

    @Test
    void shouldListOrdersWithPaging() throws Exception {
        when(orderService.getOrders(any(OrderFilters.class), anyInt(), anyInt(), isNull()))
                .thenReturn(new PageResponse<>(List.of(new OrderDTO()), 0, 10, 1L, 1));

        mockMvc.perform(get("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, STAFF)
                        .param("pnr", "NHAXE-TEST").param("tripId", "3")
                        .param("date", "2026-11-30").param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(1));
        verify(orderService).getOrders(new OrderFilters(null, "NHAXE-TEST",
                LocalDate.of(2026, 11, 30), 3L, OrderStatus.PENDING, null), 0, 10, null);
    }

    @Test
    void shouldProtectHistoryAndStaffRoutes() throws Exception {
        mockMvc.perform(get("/api/v1/orders/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/orders/mine")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, CLIENT)).andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/orders/1/pay").header(HttpHeaders.AUTHORIZATION, STAFF)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, "Bearer invalid")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE_BODY)).andExpect(status().isUnauthorized());

        when(orderService.getOrders(null, 0, 10, 2L))
                .thenReturn(new PageResponse<>(List.of(), 0, 10, 0L, 0));
        mockMvc.perform(get("/api/v1/orders/mine").param("userId", "99").header(HttpHeaders.AUTHORIZATION, CLIENT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(0));
        verify(orderService).getOrders(null, 0, 10, 2L);
    }

    @Test
    void shouldLookUpByCodeAndRejectPhoneAlone() throws Exception {
        var publicDetails = OrderLookupDTO.PublicDetails.from(OrderDTO.builder().tripId(5L).tickets(List.of()).build());
        when(orderService.lookup("SGU-ABC234", null))
                .thenReturn(new OrderLookupDTO("SGU-ABC234", OrderStatus.PENDING, null, publicDetails));
        when(orderService.lookup("SGU-MISSING", null))
                .thenThrow(new ResourceNotFoundException("Không tìm thấy vé với mã đặt chỗ đã nhập"));

        mockMvc.perform(get("/api/v1/orders/search").param("pnr", " SGU-ABC234 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pnrCode").value("SGU-ABC234"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andExpect(jsonPath("$.publicDetails.tripId").value(5))
                .andExpect(jsonPath("$.publicDetails.customerPhone").doesNotExist());
        mockMvc.perform(get("/api/v1/orders/search").param("phone", "0901112223"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/orders/search").param("pnr", "SGU-MISSING"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldThrottleBothCodeCasesTogether() throws Exception {
        var result = new OrderLookupDTO("NHAXE-TEST", OrderStatus.PENDING, null, null);
        when(orderService.lookup("NHAXE-TEST", null)).thenReturn(result);
        when(orderService.lookup("nhaxe-test", null)).thenReturn(result);
        for (int index = 0; index < 20; index++) {
            String code = index % 2 == 0 ? "NHAXE-TEST" : "nhaxe-test";
            mockMvc.perform(get("/api/v1/orders/search").param("pnr", code))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/orders/search").param("pnr", "NHAXE-TEST"))
                .andExpect(status().isTooManyRequests())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    void shouldRejectInvalidStatus() throws Exception {
        mockMvc.perform(get("/api/v1/orders").param("status", "ABC").header(HttpHeaders.AUTHORIZATION, STAFF))
                .andExpect(status().isBadRequest());
    }

    // ---------------- ĐẶT VÉ ----------------

    @Test
    void shouldCreateOrder() throws Exception {
        OrderDTO dto = new OrderDTO();
        dto.setId(4L);
        when(orderService.create(any(OrderCreateRequest.class), any(), any())).thenReturn(dto);

        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(4));
        verify(orderService).create(any(OrderCreateRequest.class), isNull(), isNull());

        mockMvc.perform(post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, CLIENT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CREATE_BODY.replace("\"tripId\": 1,", "\"tripId\": 1, \"userId\": 99,")))
                .andExpect(status().isCreated());
        verify(orderService).create(any(OrderCreateRequest.class), eq(2L), isNull());

        mockMvc.perform(post("/api/v1/orders").header(HttpHeaders.AUTHORIZATION, STAFF)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE_BODY))
                .andExpect(status().isCreated());
        verify(orderService).create(any(OrderCreateRequest.class), isNull(), eq("employee-5"));
    }

    @Test
    void shouldRejectCreateWithoutSeats() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tripId": 1, "userId": 2, "customerName": "A",
                                 "customerPhone": "0901112223", "seats": []}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").exists());
    }

    @Test
    void shouldRejectCreateWithMoreThanFiveSeats() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tripId": 1, "userId": 2, "customerName": "A",
                                 "customerPhone": "0901112223",
                                 "seats": ["1A1","1A2","1A3","1A4","1A5","1A6"]}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectCreateWithInvalidPhone() throws Exception {
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tripId": 1, "userId": 2, "customerName": "A",
                                 "customerPhone": "123", "seats": ["1A1"]}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldReturn409WhenSeatAlreadyTaken() throws Exception {
        when(orderService.create(any(OrderCreateRequest.class), isNull(), isNull()))
                .thenThrow(new DuplicateResourceException("Ghế đã có người đặt: 1B1"));

        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Ghế đã có người đặt: 1B1"));
    }

    // ---------------- SỬA / THU TẠI QUẦY / HỦY ----------------

    @Test
    void shouldUpdateOrder() throws Exception {
        OrderDTO dto = new OrderDTO();
        dto.setId(1L);
        dto.setCustomerName("Trần Văn B");
        when(orderService.update(eq(1L), any(OrderUpdateRequest.class), eq("employee-5"))).thenReturn(dto);

        mockMvc.perform(put("/api/v1/orders/1")
                        .header(HttpHeaders.AUTHORIZATION, STAFF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerName": "Trần Văn B", "customerPhone": "0912223334"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerName").value("Trần Văn B"));
    }

    @Test
    void shouldRecordCounterPaymentWithStaffIdentityFromJwt() throws Exception {
        OrderDTO dto = new OrderDTO();
        dto.setId(1L);
        when(paymentService.recordCounterPayment(1L, PaymentMethod.CASH, "employee-5")).thenReturn(dto);
        String body = "{\"method\":\"CASH\",\"staffSubject\":\"ignored\"}";

        mockMvc.perform(post("/api/v1/orders/1/counter-payments").header(HttpHeaders.AUTHORIZATION, CLIENT)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/orders/1/counter-payments").header(HttpHeaders.AUTHORIZATION, STAFF)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1));
    }

    @Test
    void shouldReturnProviderResponseAndIgnoreBrowserReturn() throws Exception {
        when(paymentService.receiveIpn(any())).thenReturn(VnpayIpnResponse.INVALID_SIGNATURE);
        mockMvc.perform(get("/api/v1/payments/vnpay/return").param("vnp_ResponseCode", "00"))
                .andExpect(status().isOk());
        verifyNoInteractions(paymentService);
        mockMvc.perform(get("/api/v1/payments/vnpay/ipn"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.RspCode").value("97"));
    }

    @Test
    void shouldCancelOrder() throws Exception {
        mockMvc.perform(delete("/api/v1/orders/1").header(HttpHeaders.AUTHORIZATION, CLIENT))
                .andExpect(status().isNoContent());
        verify(orderService).cancel(1L, 2L, null);
    }

    @Test
    void refundRequiresStaffAndExplicitConfirmation() throws Exception {
        String path = "/api/v1/orders/1/tickets/2/refunds/3";
        mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, CLIENT)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\":\"CASH\",\"actuallyRefunded\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, STAFF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\":\"CASH\",\"actuallyRefunded\":false}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(orderService);

        mockMvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, STAFF)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\":\"CASH\",\"actuallyRefunded\":true}"))
                .andExpect(status().isOk());
        verify(orderService).confirmRefund(1L, 2L, 3L, PaymentMethod.CASH, "employee-5");
    }

    @Test
    void dashboardAcceptsAdminWithBothInstants() throws Exception {
        Instant from = Instant.parse("2026-11-30T00:00:00Z");
        Instant to = Instant.parse("2026-12-01T00:00:00Z");
        when(dashboard.stats(from, to)).thenReturn(new OrderDashboardStats(BigDecimal.ZERO, 1,
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, List.of(),
                from, to, 0, List.of(), List.of()));

        String path = "/api/v1/orders/stats";
        mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, STAFF)).andExpect(status().isForbidden());
        mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, ADMIN)).andExpect(status().isBadRequest());
        mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .param("fromInclusive", from.toString()).param("toExclusive", to.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ticketsSold").value(1));
    }
}
