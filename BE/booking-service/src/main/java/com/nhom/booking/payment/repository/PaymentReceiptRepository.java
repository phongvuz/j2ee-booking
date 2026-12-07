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

import java.math.BigDecimal;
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

    String LEDGER_ROWS = """
            FROM (
                SELECT id, order_id, reference, amount / 100.0 AS amount_vnd, paid_at, received_at,
                       method, status, refund_reference, resolved_at
                FROM payment_receipts
                UNION ALL
                SELECT 'REFUND-TICKET-' || c.id, s.order_id, NULL, c.refund_amount / 100.0, NULL, c.refunded_at,
                       c.refund_method, 'REFUNDED', NULL, c.refunded_at
                FROM ticket_cancellations c JOIN order_seats s ON s.id = c.ticket_id
                WHERE c.refunded_at IS NOT NULL
                UNION ALL
                SELECT 'REFUND-ORDER-' || id, id, NULL, refund_amount, NULL, refund_confirmed_at,
                       NULL, 'REFUNDED', refund_reference, refund_confirmed_at
                FROM orders WHERE refund_confirmed_at IS NOT NULL
                UNION ALL
                SELECT 'PAYMENT-ORDER-' || o.id, o.id, NULL, o.total_price, o.paid_at, o.paid_at,
                       NULL, 'PAID', NULL, NULL
                FROM orders o WHERE o.paid_at IS NOT NULL AND NOT EXISTS (
                    SELECT 1 FROM payment_receipts r WHERE r.order_id = o.id AND r.status = 'PAID'
                )
            ) ledger
            JOIN orders o ON o.id = ledger.order_id
            WHERE ledger.status = COALESCE(CAST(:status AS text), ledger.status)
            """;

    @Query(value = """
            SELECT ledger.id, ledger.order_id AS "orderId", o.pnr_code AS pnr, ledger.reference,
                   ledger.amount_vnd AS "amountVnd", ledger.paid_at AS "paidAt", ledger.received_at AS "receivedAt",
                   ledger.method, ledger.status, ledger.refund_reference AS "refundReference", ledger.resolved_at AS "resolvedAt"
            """ + LEDGER_ROWS + " ORDER BY ledger.received_at DESC, ledger.id DESC",
            countQuery = "SELECT COUNT(*) " + LEDGER_ROWS, nativeQuery = true)
    Page<LedgerEntry> findLedger(@Param("status") String status, Pageable pageable);

    interface LedgerEntry {
        String getId();
        Long getOrderId();
        String getPnr();
        String getReference();
        BigDecimal getAmountVnd();
        Instant getPaidAt();
        Instant getReceivedAt();
        String getMethod();
        String getStatus();
        String getRefundReference();
        Instant getResolvedAt();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PaymentReceipt r where r.id = :id and r.method = com.nhom.booking.payment.entity.PaymentMethod.VNPAY")
    Optional<PaymentReceipt> findVnpayForUpdate(@Param("id") String id);
}
