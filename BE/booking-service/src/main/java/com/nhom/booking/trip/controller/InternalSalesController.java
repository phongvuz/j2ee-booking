package com.nhom.booking.trip.controller;

import com.nhom.booking.trip.repository.BookingSalesRepository;
import com.nhom.booking.trip.service.BookingSeatHolds;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/sales")
public class InternalSalesController {
    private final BookingSalesRepository sales;
    private final BookingSeatHolds holds;

    public InternalSalesController(BookingSalesRepository sales, BookingSeatHolds holds) {
        this.sales = sales;
        this.holds = holds;
    }

    public record CountsRequest(@NotNull @Size(max = 200) List<Long> ids) {}
    public record Sales(List<BookingSalesRepository.Ticket> tickets, boolean liveHold) {}
    public record Owner(@NotNull UUID ownerToken) {}
    public record LegacyRefund(String reference, String actor) {}

    @PostMapping("/counts")
    public List<BookingSalesRepository.SeatCount> counts(@Valid @RequestBody CountsRequest request) {
        return sales.seatCounts(request.ids());
    }

    @GetMapping("/{tripId}")
    @Transactional(readOnly = true)
    public Sales sales(@PathVariable long tripId) {
        return new Sales(sales.tickets(tripId), sales.hasLiveHold(tripId));
    }

    @GetMapping("/{tripId}/availability")
    public List<BookingSeatHolds.SeatState> availability(@PathVariable long tripId, @RequestParam(required = false) UUID owner) {
        return holds.availability(tripId, owner);
    }

    @PutMapping("/{tripId}/holds/{seat}")
    public Instant hold(@PathVariable long tripId, @PathVariable String seat, @Valid @RequestBody Owner owner) {
        return holds.hold(tripId, seat, owner.ownerToken());
    }

    @DeleteMapping("/{tripId}/holds/{seat}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable long tripId, @PathVariable String seat, @Valid @RequestBody Owner owner) {
        holds.release(tripId, seat, owner.ownerToken());
    }

    // Trip gọi khi đang giữ khóa dòng chuyến nên không thể có lượt giữ ghế mới chen vào.
    @DeleteMapping("/{tripId}/holds")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@PathVariable long tripId) {
        sales.releaseHolds(tripId);
    }

    @PutMapping("/{tripId}/refunds/{orderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmRefund(@PathVariable long tripId, @PathVariable long orderId, @RequestBody LegacyRefund refund) {
        sales.confirmRefund(tripId, orderId, refund.reference(), refund.actor());
    }
}
