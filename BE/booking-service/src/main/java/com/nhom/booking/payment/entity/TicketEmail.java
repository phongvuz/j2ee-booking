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

    @Enumerated(EnumType.STRING)
    private Status status;

    private int attempts;
    private Instant nextAttemptAt;

    public TicketEmail(Long orderId, String recipient, String pnr, String seatCodes, Instant now) {
        this.orderId = orderId;
        this.recipient = recipient;
        this.pnr = pnr;
        this.seatCodes = seatCodes;
        this.status = Status.PENDING;
        this.nextAttemptAt = now;
    }

    public void sent() {
        attempts++;
        status = Status.SENT;
    }

    public void retry(Instant now) {
        attempts++;
        status = Status.RETRY;
        nextAttemptAt = now.plus(Math.min(attempts, 30), ChronoUnit.MINUTES);
    }
}
