package com.nhom.booking.payment.repository;

import com.nhom.booking.payment.entity.PaymentReceipt;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface PaymentReceiptRepository extends JpaRepository<PaymentReceipt, String> {

    // Cùng mã giao dịch VNPay chỉ có một biên nhận, kể cả IPN chạy đồng thời.
    @Modifying
    @Query(value = """
            INSERT INTO payment_receipts (id, order_id, reference, method, amount, status, paid_at, received_at)
            VALUES (:id, :orderId, :reference, 'VNPAY', :amount, :status, :paidAt, :receivedAt)
            ON CONFLICT (id) DO NOTHING
            """, nativeQuery = true)
    int insertVnpay(@Param("id") String id, @Param("orderId") Long orderId,
                    @Param("reference") String reference, @Param("amount") long amount,
                    @Param("status") String status, @Param("paidAt") Instant paidAt,
                    @Param("receivedAt") Instant receivedAt);

    Page<PaymentReceipt> findByStatus(PaymentReceipt.Status status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PaymentReceipt r where r.id = :id and r.method = com.nhom.booking.payment.entity.PaymentMethod.VNPAY")
    Optional<PaymentReceipt> findVnpayForUpdate(@Param("id") String id);
}
