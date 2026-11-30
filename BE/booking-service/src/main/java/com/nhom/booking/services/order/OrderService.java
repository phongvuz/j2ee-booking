package com.nhom.booking.services.order;

import com.nhom.booking.dtos.common.PageResponse;
import com.nhom.booking.dtos.order.BookedSeatsDTO;
import com.nhom.booking.dtos.order.OrderCreateRequest;
import com.nhom.booking.dtos.order.OrderDTO;
import com.nhom.booking.dtos.order.OrderUpdateRequest;
import com.nhom.booking.entities.Order;
import com.nhom.booking.entities.OrderSeat;
import com.nhom.booking.entities.OrderStatus;
import com.nhom.booking.entities.Trip;
import com.nhom.booking.entities.User;
import com.nhom.booking.exception.DuplicateResourceException;
import com.nhom.booking.exception.InvalidStateException;
import com.nhom.booking.exception.ResourceNotFoundException;
import com.nhom.booking.interfaces.order.IOrder;
import com.nhom.booking.mappers.OrderMapper;
import com.nhom.booking.repositories.OrderRepository;
import com.nhom.booking.repositories.OrderSeatRepository;
import com.nhom.booking.repositories.TripRepository;
import com.nhom.booking.repositories.UserRepository;
import jakarta.persistence.criteria.Predicate;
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

@Service
@RequiredArgsConstructor
public class OrderService implements IOrder {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_PNR_ATTEMPTS = 10;

    private final OrderRepository orderRepository;
    private final OrderSeatRepository orderSeatRepository;
    private final TripRepository tripRepository;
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
    public PageResponse<OrderDTO> getOrders(String keyword, OrderStatus status, int page, int size, Long ownerId) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "bookingDate"));

        Specification<Order> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (ownerId != null) {
                predicates.add(cb.equal(root.get("user").get("id"), ownerId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (keyword != null && !keyword.isBlank()) {
                String like = "%" + keyword.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("pnrCode")), like),
                        cb.like(cb.lower(root.get("customerName")), like),
                        cb.like(root.get("customerPhone"), like)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<OrderDTO> result = orderRepository.findAll(spec, pageable).map(orderMapper::toDTO);
        return PageResponse.from(result);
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
        Instant departureTime = LocalDateTime.of(trip.getDepartureDate(), trip.getDepartureTime())
                .atZone(clock.getZone()).toInstant();
        if (!departureTime.isAfter(now)) {
            throw new IllegalArgumentException("Chuyến xe đã khởi hành, không thể đặt vé");
        }

        if (trip.getEmptySeats() < seatCodes.size()) {
            throw new IllegalArgumentException("Chuyến này chỉ còn " + trip.getEmptySeats() + " ghế trống");
        }

        // TODO: kiểm tra mã ghế có tồn tại trong xe của chuyến (theo bus.seat_count)
        //       sau khi nhóm thống nhất quy ước mã ghế.
        List<String> takenSeats = orderSeatRepository.findTakenSeatCodes(trip.getId(), seatCodes);
        if (!takenSeats.isEmpty()) {
            throw new DuplicateResourceException("Ghế đã có người đặt: " + String.join(", ", takenSeats));
        }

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
            order.getSeats().add(seat);
        }

        trip.setEmptySeats(trip.getEmptySeats() - seatCodes.size());

        try {
            // flush ngay để UNIQUE (trip_id, seat_code) của database là chốt chặn cuối cùng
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
        cancelAndReleaseSeats(order);
        if (staffSubject != null) {
            order.setProcessedBy(staffSubject);
        }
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
                cancelAndReleaseSeats(order);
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

    /** Đổi sang CANCELLED, xóa ghế của đơn (trả ghế) và cộng lại số ghế trống của chuyến. */
    private void cancelAndReleaseSeats(Order order) {
        Long tripId = order.getTrip().getId();
        Trip trip = tripRepository.findByIdForUpdate(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chuyến xe với id: " + tripId));

        trip.setEmptySeats(trip.getEmptySeats() + order.getSeats().size());
        order.getSeats().clear(); // orphanRemoval: xóa các dòng order_seats
        order.setStatus(OrderStatus.CANCELLED);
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
