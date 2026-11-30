package com.nhom.booking.payment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "payment_receipts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class PaymentReceipt {

    public enum Status { PAID, REVIEW }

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
}
