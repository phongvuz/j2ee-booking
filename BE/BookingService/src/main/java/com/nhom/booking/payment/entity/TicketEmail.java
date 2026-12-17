package com.nhom.booking.payment.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "ticket_emails")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TicketEmail {

    public enum Status { PENDING, RETRY, SENT }

    @Id
    private Long orderId;
    private String recipient;
    private String pnr;
    private String seatCodes;
    private String messageBody;

    @Enumerated(EnumType.STRING)
    private Status status;

    private int attempts;
    private Instant nextAttemptAt;
    private Instant kafkaRetryAt;

    public TicketEmail(Long orderId, String recipient, String pnr, String seatCodes, String messageBody, Instant now) {
        this.orderId = orderId;
        this.recipient = recipient;
        this.pnr = pnr;
        this.seatCodes = seatCodes;
        this.messageBody = messageBody;
        this.status = Status.PENDING;
        this.nextAttemptAt = now;
    }

    public String body() {
        return messageBody != null ? messageBody : "Đã thanh toán đơn " + pnr + ". Ghế " + seatCodes + ".";
    }

    public void sent() {
        attempts++;
        status = Status.SENT;
    }

    public void retry(Instant now) {
        attempts++;
        status = Status.RETRY;
        kafkaRetryAt = null;
        nextAttemptAt = now.plus(Math.min(attempts, 30), ChronoUnit.MINUTES);
    }

    public boolean readyForKafka(Instant now) {
        return status != Status.SENT && !nextAttemptAt.isAfter(now)
                && (kafkaRetryAt == null || !kafkaRetryAt.isAfter(now));
    }

    public void published(Instant now) {
        // Recover even if the notification expires in Kafka before a consumer processes it.
        kafkaRetryAt = now.plus(10, ChronoUnit.MINUTES);
    }
}
