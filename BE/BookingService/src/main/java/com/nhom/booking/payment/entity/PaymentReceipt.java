package com.nhom.booking.payment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "payment_receipts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentReceipt {

    public enum Status { PAID, REVIEW, REFUNDED }

    @Id
    private String id;
    private Long orderId;
    private String reference;

    @Enumerated(EnumType.STRING)
    private PaymentMethod method;

    private long amount;

    @Enumerated(EnumType.STRING)
    private Status status;

    private Instant paidAt;
    private Instant receivedAt;

    @Column(length = 255)
    private String staffSubject;

    @Column(length = 120)
    private String refundReference;
    private Instant resolvedAt;

    public PaymentReceipt(String id, Long orderId, String reference, PaymentMethod method, long amount,
                          Status status, Instant paidAt, Instant receivedAt, String staffSubject) {
        this.id = id;
        this.orderId = orderId;
        this.reference = reference;
        this.method = method;
        this.amount = amount;
        this.status = status;
        this.paidAt = paidAt;
        this.receivedAt = receivedAt;
        this.staffSubject = staffSubject;
    }

    public void recordReviewRefund(String refundReference, Instant resolvedAt, String staffSubject) {
        this.status = Status.REFUNDED;
        this.refundReference = refundReference;
        this.resolvedAt = resolvedAt;
        this.staffSubject = staffSubject;
    }
}
