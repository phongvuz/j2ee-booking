package TripService.trip.service;

import TripService.bus.entity.Bus;
import TripService.common.exception.BusinessConflictException;
import TripService.trip.entity.Trip;
import TripService.trip.repository.TripSalesRepository.Ticket;
import java.util.List;

/** The caller reads this snapshot while holding the trip lock. */
public record TripSales(List<Ticket> tickets, boolean liveHold) {

    public boolean hasHistory() {
        return !tickets.isEmpty();
    }

    public boolean hasActiveTickets() {
        return tickets.stream().anyMatch(ticket -> !"CANCELLED".equals(ticket.status()));
    }

    public boolean hasHolds() {
        return liveHold || tickets.stream().anyMatch(ticket -> "PENDING".equals(ticket.status()));
    }

    public void requireClosable() {
        if (hasHolds() || hasActiveTickets()) {
            throw new BusinessConflictException("Cần nhả ghế đang giữ và hủy các vé còn hiệu lực trước.");
        }
        if (tickets.stream().anyMatch(Ticket::needsRefundReview)) {
            throw new BusinessConflictException("Cần hoàn tiền hoặc đối soát các vé đã hủy trước.");
        }
    }

    public void requireCompatibleBus(Trip trip, Bus next) {
        if (!hasHistory()) return;
        Bus old = trip.getBus();
        if (old.getSeatCount() != next.getSeatCount()
                || !old.getSeatLayoutVersion().equals(next.getSeatLayoutVersion())) {
            throw new BusinessConflictException("Chuyến đã có lịch sử vé. Xe thay thế phải có cùng sức chứa và sơ đồ ghế.");
        }
        for (Ticket ticket : tickets) {
            if (ticket.seats() == null || ticket.seats().isBlank()) {
                throw new BusinessConflictException("Không thể xác minh ghế gốc trong lịch sử vé.");
            }
            for (String seat : ticket.seats().split(",")) {
                if (!TripSeats.contains(next, seat)) {
                    throw new BusinessConflictException("Xe thay thế không có ghế " + seat + " đã ghi trong lịch sử vé.");
                }
            }
        }
    }
}
