package com.nhom.booking.payment.service;

import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.payment.dto.CheckoutRequest;
import com.nhom.booking.payment.dto.CheckoutResponse;
import com.nhom.booking.payment.dto.CounterOrderRequest;
import com.nhom.booking.payment.dto.PaymentReviewResponse;
import com.nhom.booking.payment.dto.VnpayIpnResponse;
import com.nhom.booking.payment.dto.VnpayPaymentStatus;
import com.nhom.booking.order.entity.Order;
import com.nhom.booking.order.entity.OrderSeat;
import com.nhom.booking.order.entity.OrderStatus;
import com.nhom.booking.payment.entity.PaymentMethod;
import com.nhom.booking.payment.entity.PaymentReceipt;
import com.nhom.booking.payment.entity.VnpayAttempt;
import com.nhom.booking.common.exception.InvalidStateException;
import com.nhom.booking.common.exception.ResourceNotFoundException;
import com.nhom.booking.order.service.OrderService;
import com.nhom.booking.order.mapper.OrderMapper;
import com.nhom.booking.order.repository.OrderRepository;
import com.nhom.booking.payment.repository.PaymentReceiptRepository;
import com.nhom.booking.payment.repository.VnpayAttemptRepository;
import com.nhom.booking.trip.entity.Trip;
import com.nhom.booking.trip.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MultiValueMap;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final OrderRepository orders;
    private final VnpayAttemptRepository attempts;
    private final PaymentReceiptRepository receipts;
    private final VnpayGateway gateway;
    private final TicketEmailService emails;
    private final OrderService orderService;
    private final OrderMapper mapper;
    private final Clock clock;
    private final TripRepository trips;

    @Transactional
    public CheckoutResponse startCheckout(CheckoutRequest request, String normalizedPhone, String ipAddress) {
        String pnr = request.pnr().trim().toUpperCase(Locale.ROOT);
        Order order = orders.findByLookupForUpdate(pnr, normalizedPhone)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé với thông tin đã nhập"));
        Trip trip = lockTrip(order);
        Instant now = clock.instant();
        requirePayable(order, trip, now);
        if (order.getCustomerEmail() == null) {
            if (request.email() == null || request.email().isBlank()) {
                throw new IllegalArgumentException("Vui lòng nhập email để nhận vé.");
            }
            order.setCustomerEmail(request.email());
        }

        String reference = newReference();
        var attempt = new VnpayAttempt(reference, order.getId(), requireAmount(order), order.getExpiresAt(),
                order.getPaymentRevision());
        String url = gateway.checkoutUrl(attempt, order.getPnrCode(), ipAddress, now);
        attempts.save(attempt);
        return new CheckoutResponse(reference, url, attempt.getExpiresAt());
    }

    @Transactional
    public VnpayIpnResponse receiveIpn(MultiValueMap<String, String> parameters) {
        var fields = gateway.verify(parameters);
        if (fields.isEmpty()) return VnpayIpnResponse.INVALID_SIGNATURE;
        String reference = fields.getOrDefault("vnp_TxnRef", "");
        if (!reference.matches("[a-f0-9]{32}")) return VnpayIpnResponse.NOT_FOUND;

        VnpayAttempt attempt = attempts.findById(reference).orElse(null);
        if (attempt == null) return VnpayIpnResponse.NOT_FOUND;
        Order order = orders.findByIdForUpdate(attempt.getOrderId()).orElse(null);
        if (order == null) return VnpayIpnResponse.NOT_FOUND;

        if (!amountMatches(fields, attempt)) {
            return VnpayIpnResponse.AMOUNT_MISMATCH;
        }

        if (!hasResultCodes(fields)) return VnpayIpnResponse.ERROR;
        if (!reportsSuccess(fields)) return VnpayIpnResponse.ACCEPTED;

        String receiptId = receiptId(fields);
        if (receiptId == null) return VnpayIpnResponse.ERROR;
        Trip trip = lockTrip(order);
        Instant now = clock.instant();
        Instant paidAt = now;
        String payDate = fields.getOrDefault("vnp_PayDate", "");
        if (!payDate.isEmpty()) {
            try {
                paidAt = LocalDateTime.parse(payDate, VnpayGateway.DATE_FORMAT).atZone(clock.getZone()).toInstant();
            } catch (DateTimeParseException exception) {
                return VnpayIpnResponse.ERROR;
            }
        }
        boolean seatCanBeSold = isPayable(order, trip, now) && paidAt.isBefore(attempt.getExpiresAt())
                && now.isBefore(attempt.getExpiresAt()) && order.getPaymentRevision() == attempt.getOrderRevision()
                && pendingAmount(order) == attempt.getAmount();
        var status = seatCanBeSold ? PaymentReceipt.Status.PAID : PaymentReceipt.Status.REVIEW;
        if (receipts.insertVnpay(receiptId, order.getId(), reference, attempt.getAmount(),
                status.name(), paidAt, now) == 0) return VnpayIpnResponse.DUPLICATE;

        if (seatCanBeSold) {
            confirmOrder(order, PaymentMethod.VNPAY, paidAt, now);
        } else if (order.getStatus() == OrderStatus.PENDING && order.paymentExpiredAt(now)) {
            orderService.expireOrder(order.getId());
        }
        return VnpayIpnResponse.ACCEPTED;
    }

    @Transactional(readOnly = true)
    public VnpayPaymentStatus readVnpayStatus(MultiValueMap<String, String> parameters) {
        var fields = gateway.verify(parameters);
        String reference = fields.getOrDefault("vnp_TxnRef", "");
        if (!reference.matches("[a-f0-9]{32}") || !hasResultCodes(fields)) return VnpayPaymentStatus.INVALID;

        VnpayAttempt attempt = attempts.findById(reference).orElse(null);
        if (attempt == null || !amountMatches(fields, attempt)) return VnpayPaymentStatus.INVALID;
        if (!reportsSuccess(fields)) return VnpayPaymentStatus.FAILED;

        String receiptId = receiptId(fields);
        if (receiptId == null) return VnpayPaymentStatus.INVALID;

        // Return URL chỉ đọc biên nhận. IPN là nơi duy nhất chốt thanh toán VNPay.
        PaymentReceipt receipt = receipts.findById(receiptId).orElse(null);
        if (receipt == null) return VnpayPaymentStatus.PENDING;
        if (!reference.equals(receipt.getReference()) || !attempt.getOrderId().equals(receipt.getOrderId())
                || receipt.getMethod() != PaymentMethod.VNPAY || receipt.getAmount() != attempt.getAmount()) {
            return VnpayPaymentStatus.INVALID;
        }
        return switch (receipt.getStatus()) {
            case PAID -> VnpayPaymentStatus.PAID;
            case REVIEW -> VnpayPaymentStatus.REVIEW;
            case REFUNDED -> VnpayPaymentStatus.REFUNDED;
        };
    }

    private static boolean amountMatches(Map<String, String> fields, VnpayAttempt attempt) {
        String amount = fields.getOrDefault("vnp_Amount", "");
        return amount.matches("[0-9]{1,12}") && Long.parseLong(amount) == attempt.getAmount();
    }

    private static boolean hasResultCodes(Map<String, String> fields) {
        return fields.getOrDefault("vnp_ResponseCode", "").matches("[0-9]{2}")
                && fields.getOrDefault("vnp_TransactionStatus", "").matches("[0-9]{2}");
    }

    private static boolean reportsSuccess(Map<String, String> fields) {
        return "00".equals(fields.get("vnp_ResponseCode")) && "00".equals(fields.get("vnp_TransactionStatus"));
    }

    private static String receiptId(Map<String, String> fields) {
        String transactionNo = fields.getOrDefault("vnp_TransactionNo", "");
        if (!transactionNo.matches("[0-9]{1,15}")) return null;
        long number = Long.parseLong(transactionNo);
        return number > 0 ? "VNP-" + number : null;
    }

    @Transactional
    public OrderDTO recordCounterPayment(Long id, PaymentMethod method, String staffSubject) {
        if (!method.isCounterMethod()) {
            throw new IllegalArgumentException("Phương thức thu tại quầy phải là CASH hoặc BANK_TRANSFER.");
        }
        Order order = orders.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn hàng."));
        Trip trip = lockTrip(order);
        Instant now = clock.instant();
        requirePayable(order, trip, now);
        receipts.save(new PaymentReceipt(newReference(), id, null, method, requireAmount(order),
                PaymentReceipt.Status.PAID, now, now, staffSubject));
        order.setProcessedBy(staffSubject);
        confirmOrder(order, method, now, now);
        return mapper.toDTO(order);
    }

    @Transactional
    public OrderDTO createCounterOrder(CounterOrderRequest input, String staffSubject) {
        OrderDTO order = orderService.create(input.order(), null, staffSubject);
        return input.paymentMethod() == null ? order : recordCounterPayment(order.getId(), input.paymentMethod(), staffSubject);
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentReviewResponse> getReview(int page, int size) {
        return getLedger(page, size, PaymentReceipt.Status.REVIEW);
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentReviewResponse> getLedger(int page, int size, PaymentReceipt.Status status) {
        var pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)),
                Sort.by(Sort.Direction.DESC, "receivedAt", "id"));
        var pageOfReceipts = status == null ? receipts.findAll(pageable) : receipts.findByStatus(status, pageable);
        return PageResponse.from(pageOfReceipts
                .map(receipt -> new PaymentReviewResponse(receipt.getId(), receipt.getOrderId(),
                        receipt.getReference(), BigDecimal.valueOf(receipt.getAmount(), 2),
                        receipt.getPaidAt(), receipt.getReceivedAt(), receipt.getMethod().name(), receipt.getStatus().name(),
                        receipt.getRefundReference(), receipt.getResolvedAt())));
    }

    @Transactional
    public void confirmReviewRefund(String id, String reference, String staffSubject) {
        var receipt = receipts.findVnpayForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy giao dịch VNPay."));
        String refundReference = reference.strip();
        if (receipt.getStatus() == PaymentReceipt.Status.REFUNDED && refundReference.equals(receipt.getRefundReference())) return;
        if (receipt.getStatus() != PaymentReceipt.Status.REVIEW) {
            throw new InvalidStateException("Giao dịch không còn chờ đối soát.");
        }
        receipt.recordReviewRefund(refundReference, clock.instant(), staffSubject);
    }

    private Trip lockTrip(Order order) {
        return trips.findByIdForUpdate(order.getTrip().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuyến xe."));
    }

    private boolean isPayable(Order order, Trip trip, Instant now) {
        return order.getStatus() == OrderStatus.PENDING && !order.paymentExpiredAt(now)
                && trip.canBookAt(now, clock.getZone())
                && order.getSeats().stream().anyMatch(ticket -> ticket.getStatus() == OrderStatus.PENDING);
    }

    private void requirePayable(Order order, Trip trip, Instant now) {
        if (!isPayable(order, trip, now)) throw new InvalidStateException("Đơn đã hết hạn hoặc không còn chờ thanh toán.");
    }

    private long pendingAmount(Order order) {
        return order.getSeats().stream().filter(ticket -> ticket.getStatus() == OrderStatus.PENDING)
                .map(OrderSeat::getUnitPrice).reduce(BigDecimal.ZERO, BigDecimal::add)
                .movePointRight(2).longValueExact();
    }

    private long requireAmount(Order order) {
        long amount = pendingAmount(order);
        if (amount <= 0) throw new InvalidStateException("Số tiền đơn phải lớn hơn 0.");
        return amount;
    }

    private void confirmOrder(Order order, PaymentMethod method, Instant paidAt, Instant now) {
        order.getSeats().stream().filter(ticket -> ticket.getStatus() == OrderStatus.PENDING)
                .forEach(ticket -> ticket.markPaid(method, paidAt));
        order.refreshStatus();
        emails.enqueue(order, now);
    }

    private String newReference() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
