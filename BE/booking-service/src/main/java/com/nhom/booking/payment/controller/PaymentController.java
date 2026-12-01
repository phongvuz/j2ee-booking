package com.nhom.booking.payment.controller;

import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.common.dto.ApiResponse;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.payment.dto.CheckoutRequest;
import com.nhom.booking.payment.dto.CheckoutResponse;
import com.nhom.booking.payment.dto.CounterOrderRequest;
import com.nhom.booking.payment.dto.CounterPaymentRequest;
import com.nhom.booking.payment.dto.PaymentReviewResponse;
import com.nhom.booking.payment.dto.VnpayIpnResponse;
import com.nhom.booking.payment.dto.VnpayPaymentStatus;
import com.nhom.booking.payment.entity.PaymentReceipt;
import com.nhom.booking.order.service.BookingLookupLimit;
import com.nhom.booking.order.service.BookingPhone;
import com.nhom.booking.payment.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService payments;
    private final BookingLookupLimit lookupLimit;

    @PostMapping("/payments/vnpay")
    public ResponseEntity<?> startCheckout(@Valid @RequestBody CheckoutRequest input, HttpServletRequest request) {
        String phone = BookingPhone.normalize(input.phone());
        if (phone == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy vé với thông tin đã nhập");
        }
        int retryAfter = lookupLimit.retryAfter(phone, request.getRemoteAddr());
        if (retryAfter > 0) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Integer.toString(retryAfter))
                    .body(Map.of("status", 429, "error", "Too Many Requests",
                            "message", "Bạn thử quá nhiều lần. Vui lòng thử lại sau."));
        }
        CheckoutResponse checkout = payments.startCheckout(input, phone, request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(201, checkout));
    }

    @GetMapping("/payments/vnpay/ipn")
    public ResponseEntity<VnpayIpnResponse> receiveIpn(@RequestParam MultiValueMap<String, String> parameters) {
        VnpayIpnResponse result;
        try {
            result = payments.receiveIpn(parameters);
        } catch (RuntimeException exception) {
            // VNPay nhận HTTP 200 và quyết định gửi lại theo RspCode.
            log.error("Không thể xử lý IPN VNPay.", exception);
            result = VnpayIpnResponse.ERROR;
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    @GetMapping("/payments/vnpay/return")
    public ResponseEntity<ApiResponse<String>> showReturn() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(200, "Tra cứu vé để xem trạng thái thanh toán đã được máy chủ xác nhận."));
    }

    @PostMapping("/payments/vnpay/return")
    public ResponseEntity<Void> confirmReturn(@RequestParam MultiValueMap<String, String> parameters) {
        var result = payments.receiveIpn(parameters);
        if (!VnpayIpnResponse.ACCEPTED.equals(result) && !VnpayIpnResponse.DUPLICATE.equals(result)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kết quả thanh toán VNPay không hợp lệ.");
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/payments/vnpay/status")
    public ResponseEntity<ApiResponse<VnpayPaymentStatus>> vnpayStatus(
            @RequestParam MultiValueMap<String, String> parameters) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ApiResponse<>(200, payments.readVnpayStatus(parameters)));
    }

    @PostMapping("/orders/{id}/counter-payments")
    public ApiResponse<OrderDTO> recordCounterPayment(@PathVariable Long id, @Valid @RequestBody CounterPaymentRequest input,
                                                      JwtAuthenticationToken session) {
        return new ApiResponse<>(200, payments.recordCounterPayment(id, input.method(), session.getToken().getSubject()));
    }

    @PostMapping("/orders/counter")
    public ResponseEntity<ApiResponse<OrderDTO>> createCounterOrder(@Valid @RequestBody CounterOrderRequest input,
                                                                    JwtAuthenticationToken session) {
        OrderDTO order = payments.createCounterOrder(input, session.getToken().getSubject());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(201, order));
    }

    @GetMapping("/payments/review")
    public ApiResponse<PageResponse<PaymentReviewResponse>> getReview(@RequestParam(defaultValue = "0") int page,
                                                                     @RequestParam(defaultValue = "10") int size) {
        return new ApiResponse<>(200, payments.getReview(page, size));
    }

    @PutMapping("/payments/review/{id}/refund")
    public ResponseEntity<Void> confirmReviewRefund(@PathVariable String id, @Valid @RequestBody ReviewRefund input,
                                                     JwtAuthenticationToken session) {
        payments.confirmReviewRefund(id, input.reference(), session.getName());
        return ResponseEntity.noContent().build();
    }

    public record ReviewRefund(@NotBlank @Size(max = 120) String reference, @AssertTrue boolean actuallyRefunded) {}

    @GetMapping("/payments/ledger")
    public PageResponse<PaymentReviewResponse> getLedger(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) PaymentReceipt.Status status) {
        return payments.getLedger(page, size, status);
    }
}
