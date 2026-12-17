package com.nhom.booking.order.service;

import com.nhom.booking.common.dto.PageResponse;
import com.nhom.booking.trip.dto.BookedSeatsDTO;
import com.nhom.booking.order.dto.OrderCreateRequest;
import com.nhom.booking.order.dto.OrderDTO;
import com.nhom.booking.order.dto.OrderFilters;
import com.nhom.booking.order.dto.OrderLookupDTO;
import com.nhom.booking.order.dto.OrderUpdateRequest;
import com.nhom.booking.payment.entity.PaymentMethod;

import java.util.List;

public interface OrderService {

    // ---------- Đọc ----------

    /** Chi tiết một đơn theo id. */
    OrderDTO getById(Long id, Long ownerId);

    /** Danh sách đơn cho admin: lọc theo từ khóa (PNR, tên, SĐT) và trạng thái, có phân trang. */
    PageResponse<OrderDTO> getOrders(OrderFilters filters, int page, int size, Long ownerId);

    /** Tra cứu trạng thái theo PNR, kèm chi tiết nếu tài khoản đã đăng nhập là chủ đơn. */
    OrderLookupDTO lookup(String pnr, Long ownerId);

    /** Ghế đã có người đặt của một chuyến (để tô xám trên sơ đồ ghế). */
    BookedSeatsDTO getBookedSeats(Long tripId);

    // ---------- Ghi ----------

    /** Đặt vé: kiểm tra chuyến và ghế, sinh PNR, tính tiền, trừ số ghế trống. Đơn mới ở trạng thái PENDING. */
    OrderDTO create(OrderCreateRequest request, Long ownerId, String staffSubject);

    /** Sửa tên và số điện thoại khách (không sửa được đơn đã hủy). */
    OrderDTO update(Long id, OrderUpdateRequest request, String staffSubject);

    /** Hủy đơn (xóa mềm): đổi sang CANCELLED, trả ghế và cộng lại số ghế trống. */
    void cancel(Long id, Long ownerId, String staffSubject);

    OrderDTO cancelTicket(Long orderId, Long ticketId, String staffSubject);

    OrderDTO restoreTicket(Long orderId, Long ticketId, String staffSubject);

    OrderDTO confirmRefund(Long orderId, Long ticketId, Long cancellationId, PaymentMethod method, String staffSubject);

    // ---------- Tự hủy đơn quá hạn ----------

    /** Id các đơn PENDING đã đến hạn thanh toán. */
    List<Long> findExpiredOrderIds();

    /** Hủy một đơn quá hạn (bỏ qua nếu trong lúc đó đơn đã được thanh toán hoặc hủy). */
    void expireOrder(Long id);
}
