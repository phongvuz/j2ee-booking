package com.nhom.booking.order.service.impl;

import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.trip.dto.BookedSeatsDTO;
import com.nhom.booking.order.dto.OrderCreateRequest;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.order.dto.OrderFilters;
import com.nhom.booking.order.dto.OrderUpdateRequest;
import com.nhom.booking.order.entity.Order;
import com.nhom.booking.order.entity.OrderSeat;
import com.nhom.booking.order.entity.OrderStatus;
import com.nhom.booking.payment.entity.PaymentMethod;
import com.nhom.booking.trip.entity.Trip;
import com.nhom.booking.order.entity.User;
import com.nhom.booking.common.exception.DuplicateResourceException;
import com.nhom.booking.common.exception.InvalidStateException;
import com.nhom.booking.common.exception.ResourceNotFoundException;
import com.nhom.booking.order.service.BookingPhone;
import com.nhom.booking.order.service.OrderService;
import com.nhom.booking.order.service.PnrGenerator;
import com.nhom.booking.order.mapper.OrderMapper;
import com.nhom.booking.order.repository.OrderRepository;
import com.nhom.booking.order.repository.OrderSeatRepository;
import com.nhom.booking.trip.repository.SeatHoldRepository;
import com.nhom.booking.trip.repository.TripRepository;
import com.nhom.booking.order.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_PNR_ATTEMPTS = 10;

    private final OrderRepository orderRepository;
    private final OrderSeatRepository orderSeatRepository;
    private final TripRepository tripRepository;
    private final SeatHoldRepository seatHoldRepository;
    private final UserRepository userRepository;
    private final PnrGenerator pnrGenerator;
    private final OrderMapper orderMapper;
    private final Clock clock;

    @Value("${app.order.pending-timeout-minutes:15}")
    private int paymentTimeoutMinutes = 15;

    // =====================================================================
    // ĐỌC
    // =====================================================================

    @Override
    @Transactional(readOnly = true)
    public OrderDTO getById(Long id, Long ownerId) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> orderNotFound(id));
        checkOwner(order, ownerId);
        return orderMapper.toDTO(order);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<OrderDTO> getOrders(OrderFilters filters, int page, int size, Long ownerId) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "bookingDate", "id"));

        Specification<Order> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (ownerId != null) {
                predicates.add(cb.equal(root.get("user").get("id"), ownerId));
            }
            if (filters != null) {
                addOrderFilters(filters, root, cb, predicates);
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<OrderDTO> result = orderRepository.findAll(spec, pageable).map(orderMapper::toDTO);
        return PageResponse.from(result);
    }

    private void addOrderFilters(OrderFilters filters, Root<Order> order, CriteriaBuilder cb, List<Predicate> predicates) {
        if (filters.status() != null) {
            predicates.add(cb.equal(order.get("status"), filters.status()));
        }
        if (filters.pnr() != null && !filters.pnr().isBlank()) {
            predicates.add(cb.equal(cb.upper(order.get("pnrCode")), filters.pnr().trim().toUpperCase(Locale.ROOT)));
        }
        if (filters.tripId() != null) {
            predicates.add(cb.equal(order.get("trip").get("id"), filters.tripId()));
        }
        if (filters.date() != null) {
            predicates.add(cb.greaterThanOrEqualTo(order.get("bookingDate"), filters.date().atStartOfDay()));
            predicates.add(cb.lessThan(order.get("bookingDate"), filters.date().plusDays(1).atStartOfDay()));
        }
        if (filters.keyword() != null && !filters.keyword().isBlank()) {
            String like = "%" + filters.keyword().trim().toLowerCase(Locale.ROOT) + "%";
            predicates.add(cb.or(cb.like(cb.lower(order.get("pnrCode")), like),
                    cb.like(cb.lower(order.get("customerName")), like),
                    cb.like(order.get("customerPhone"), like)));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public OrderDTO lookup(String pnr, String phone) {
        String normalizedPhone = BookingPhone.normalize(phone);
        if (pnr == null || pnr.isBlank() || pnr.length() > 30 || normalizedPhone == null) {
            throw lookupNotFound();
        }
        Order order = orderRepository
                .findByPnrCodeIgnoreCaseAndCustomerPhone(pnr.trim(), normalizedPhone)
                .orElseThrow(this::lookupNotFound);
        OrderDTO result = orderMapper.toDTO(order);
        result.setUserId(null);
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public BookedSeatsDTO getBookedSeats(Long tripId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy chuyến xe với id: " + tripId
                ));

        List<String> bookedSeats =
                orderSeatRepository.findSeatCodesByTripId(tripId);

        return new BookedSeatsDTO(
                tripId,
                bookedSeats,
                trip.getEmptySeats()
        );
    }

    // =====================================================================
    // GHI
    // =====================================================================

    @Override
    @Transactional
    public OrderDTO create(OrderCreateRequest request, Long ownerId, String staffSubject) {
        List<String> seatCodes = request.getSeats();
        if (new HashSet<>(seatCodes).size() != seatCodes.size()) {
            throw new IllegalArgumentException("Danh sách ghế bị trùng nhau");
        }

        User user = ownerId == null ? null : userRepository.findById(ownerId)
                .filter(account -> "CLIENT".equals(account.getRole()))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản đặt vé"));

        // Khóa dòng chuyến: các lần đặt/hủy cùng chuyến sẽ được xử lý lần lượt
        Trip trip = tripRepository.findByIdForUpdate(request.getTripId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy chuyến xe với id: " + request.getTripId()));

        Instant now = clock.instant();
        Instant departureTime = trip.departureAt(clock.getZone());
        if (!trip.canBookAt(now, clock.getZone())) {
            throw new IllegalArgumentException("Chuyến xe đã đóng hoặc khởi hành, không thể đặt vé");
        }

        if (trip.getEmptySeats() < seatCodes.size()) {
            throw new IllegalArgumentException("Chuyến này chỉ còn " + trip.getEmptySeats() + " ghế trống");
        }

        List<String> takenSeats = orderSeatRepository.findTakenSeatCodes(trip.getId(), seatCodes);
        if (!takenSeats.isEmpty()) {
            throw new DuplicateResourceException("Ghế đã có người đặt: " + String.join(", ", takenSeats));
        }
        seatHoldRepository.claimForBooking(trip.getId(), trip.getBusId(), seatCodes, request.getHoldOwnerToken(), request.isRequireHold());

        Order order = new Order();
        order.setPnrCode(generateUniquePnr());
        order.setCustomerName(request.getCustomerName().trim());
        order.setCustomerPhone(requirePhone(request.getCustomerPhone()));
        String email = request.getCustomerEmail();
        if (email != null && !email.isBlank()) {
            order.setCustomerEmail(email.trim());
        }
        order.setTrip(trip);
        order.setUser(user);
        order.setProcessedBy(staffSubject);
        order.setTotalPrice(trip.getPrice().multiply(BigDecimal.valueOf(seatCodes.size())));
        order.setOriginalSeats(String.join(",", seatCodes));
        order.setStatus(OrderStatus.PENDING);
        order.setBookingDate(LocalDateTime.ofInstant(now, clock.getZone()));
        Instant paymentDeadline = now.plus(paymentTimeoutMinutes, ChronoUnit.MINUTES);
        Instant expiresAt = departureTime.isBefore(paymentDeadline) ? departureTime : paymentDeadline;
        order.setExpiresAt(expiresAt.truncatedTo(ChronoUnit.SECONDS));

        for (String code : seatCodes) {
            OrderSeat seat = new OrderSeat();
            seat.setOrder(order);
            seat.setTripId(trip.getId());
            seat.setSeatCode(code);
            seat.setUnitPrice(trip.getPrice());
            order.getSeats().add(seat);
        }

        trip.setEmptySeats(trip.getEmptySeats() - seatCodes.size());

        try {
            // Index duy nhất của vé còn hiệu lực chặn trùng ghế.
            orderRepository.saveAndFlush(order);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException("Ghế vừa có người đặt trước, vui lòng chọn ghế khác");
        }

        return orderMapper.toDTO(order);
    }

    @Override
    @Transactional
    public OrderDTO update(Long id, OrderUpdateRequest request, String staffSubject) {
        Order order = getOrderForUpdate(id);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidStateException("Không thể sửa đơn đã hủy");
        }
        order.setCustomerName(request.getCustomerName().trim());
        order.setCustomerPhone(requirePhone(request.getCustomerPhone()));
        order.setProcessedBy(staffSubject);
        return orderMapper.toDTO(order);
    }

    @Override
    @Transactional
    public void cancel(Long id, Long ownerId, String staffSubject) {
        Order order = getOrderForUpdate(id);
        checkOwner(order, ownerId);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidStateException("Đơn đã được hủy trước đó");
        }
        var activeTickets = order.getSeats().stream().filter(ticket -> ticket.getStatus() != OrderStatus.CANCELLED).toList();
        Trip trip = lockTrip(order);
        if (ownerId != null && !trip.canBookAt(clock.instant(), clock.getZone())) {
            throw new InvalidStateException("Chỉ có thể tự hủy vé trước giờ xuất bến của chuyến đang mở bán.");
        }
        cancelAndReleaseSeats(order, trip, activeTickets, staffSubject);
    }

    @Override
    @Transactional
    public OrderDTO cancelTicket(Long orderId, Long ticketId, String staffSubject) {
        Order order = getOrderForUpdate(orderId);
        OrderSeat ticket = findTicket(order, ticketId);
        if (ticket.getStatus() == OrderStatus.CANCELLED) {
            throw new InvalidStateException("Vé đã được hủy trước đó.");
        }
        cancelAndReleaseSeats(order, lockTrip(order), List.of(ticket), staffSubject);
        orderRepository.flush();
        return orderMapper.toDTO(order);
    }

    @Override
    @Transactional
    public OrderDTO restoreTicket(Long orderId, Long ticketId, String staffSubject) {
        Order order = getOrderForUpdate(orderId);
        OrderSeat ticket = findTicket(order, ticketId);
        var cancellation = ticket.latestCancellation();
        if (ticket.getStatus() != OrderStatus.CANCELLED || cancellation == null) {
            throw new InvalidStateException("Chỉ có thể khôi phục vé đã hủy.");
        }
        if (cancellation.getRestoredAt() != null) {
            throw new InvalidStateException("Lần hủy này đã được khôi phục.");
        }
        Trip trip = lockTrip(order);
        Instant now = clock.instant();
        if (order.paymentExpiredAt(now) || !trip.canBookAt(now, clock.getZone())) {
            throw new InvalidStateException("Đơn đã hết hạn hoặc chuyến đã đóng hay khởi hành.");
        }
        if (trip.getEmptySeats() < 1 || !orderSeatRepository.findTakenSeatCodes(trip.getId(), List.of(ticket.getSeatCode())).isEmpty()) {
            throw new DuplicateResourceException("Ghế không còn trống.");
        }
        seatHoldRepository.claimForBooking(trip.getId(), trip.getBusId(), List.of(ticket.getSeatCode()), null, false);

        OrderStatus nextStatus = cancellation.getRefundedAt() == null ? cancellation.getPreviousStatus() : OrderStatus.PENDING;
        ticket.setStatus(nextStatus);
        if (nextStatus == OrderStatus.PENDING) {
            ticket.setPaymentMethod(null);
            ticket.setLastPaidAt(null);
        }
        cancellation.restore(now, staffSubject);
        trip.setEmptySeats(trip.getEmptySeats() - 1);
        order.setProcessedBy(staffSubject);
        order.ticketsChanged();
        return orderMapper.toDTO(order);
    }

    @Override
    @Transactional
    public OrderDTO confirmRefund(Long orderId, Long ticketId, Long cancellationId, PaymentMethod method, String staffSubject) {
        if (!method.isCounterMethod()) {
            throw new IllegalArgumentException("Phương thức hoàn phải là CASH hoặc BANK_TRANSFER.");
        }
        Order order = getOrderForUpdate(orderId);
        OrderSeat ticket = findTicket(order, ticketId);
        var cancellation = ticket.getCancellations().stream().filter(item -> cancellationId.equals(item.getId()))
                .findFirst().orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khoản chờ hoàn."));
        if (cancellation.getRefundedAt() != null && method == cancellation.getRefundMethod()) {
            return orderMapper.toDTO(order); // Gửi lại cùng xác nhận giữ nguyên thời điểm thực hoàn.
        }
        if (!cancellation.isRefundDue()) {
            throw new InvalidStateException("Khoản hoàn đã được xử lý hoặc vé đã khôi phục.");
        }
        cancellation.confirmRefund(method, clock.instant(), staffSubject);
        order.setProcessedBy(staffSubject);
        return orderMapper.toDTO(order);
    }

    // =====================================================================
    // TỰ HỦY ĐƠN QUÁ HẠN
    // =====================================================================

    @Override
    @Transactional(readOnly = true)
    public List<Long> findExpiredOrderIds() {
        return orderRepository.findExpiredIds(OrderStatus.PENDING, clock.instant());
    }

    @Override
    @Transactional
    public void expireOrder(Long id) {
        orderRepository.findByIdForUpdate(id).ifPresent(order -> {
            // đọc lại sau khi khóa: nếu vừa được thanh toán hoặc hủy thì bỏ qua
            if (order.getStatus() == OrderStatus.PENDING && order.paymentExpiredAt(clock.instant())) {
                var pendingTickets = order.getSeats().stream().filter(ticket -> ticket.getStatus() == OrderStatus.PENDING).toList();
                cancelAndReleaseSeats(order, lockTrip(order), pendingTickets, null);
            }
        });
    }

    // =====================================================================
    // HÀM PHỤ
    // =====================================================================

    private Order getOrderForUpdate(Long id) {
        return orderRepository.findByIdForUpdate(id).orElseThrow(() -> orderNotFound(id));
    }

    private ResourceNotFoundException orderNotFound(Long id) {
        return new ResourceNotFoundException("Không tìm thấy đơn hàng với id: " + id);
    }

    private void checkOwner(Order order, Long ownerId) {
        if (ownerId != null && (order.getUser() == null || !ownerId.equals(order.getUser().getId()))) {
            throw orderNotFound(order.getId());
        }
    }

    private ResourceNotFoundException lookupNotFound() {
        return new ResourceNotFoundException("Không tìm thấy vé với thông tin đã nhập");
    }

    private String requirePhone(String phone) {
        String normalized = BookingPhone.normalize(phone);
        if (normalized == null) {
            throw new IllegalArgumentException("Số điện thoại không hợp lệ");
        }
        return normalized;
    }

    private OrderSeat findTicket(Order order, Long ticketId) {
        return order.getSeats().stream().filter(ticket -> ticketId.equals(ticket.getId())).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé trong đơn."));
    }

    private Trip lockTrip(Order order) {
        Long tripId = order.getTrip().getId();
        return tripRepository.findByIdForUpdate(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuyến xe với id: " + tripId));
    }

    private void cancelAndReleaseSeats(Order order, Trip trip, List<OrderSeat> tickets, String staffSubject) {
        Instant now = clock.instant();
        for (OrderSeat ticket : tickets) {
            ticket.cancel(now, staffSubject);
        }
        trip.setEmptySeats(trip.getEmptySeats() + tickets.size());
        if (staffSubject != null) {
            order.setProcessedBy(staffSubject);
        }
        order.ticketsChanged();
    }

    private String generateUniquePnr() {
        for (int i = 0; i < MAX_PNR_ATTEMPTS; i++) {
            String pnr = pnrGenerator.generate();
            if (!orderRepository.existsByPnrCode(pnr)) {
                return pnr;
            }
        }
        throw new IllegalStateException("Không thể sinh mã PNR duy nhất");
    }
}
