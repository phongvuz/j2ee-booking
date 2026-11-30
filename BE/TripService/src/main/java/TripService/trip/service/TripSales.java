package TripService.trip.service;

import TripService.bus.entity.Bus;
import TripService.common.exception.BusinessConflictException;
import TripService.trip.entity.Trip;
import TripService.trip.repository.TripSalesRepository.Ticket;
import java.util.List;

/** The caller reads this snapshot while holding the trip lock. */
public record TripSales(List<Ticket> tickets, boolean liveHold, boolean seatsTaken) {

    public boolean hasHistory() {
        return seatsTaken || !tickets.isEmpty();
    }

    public boolean hasActiveTickets() {
        return seatsTaken || tickets.stream().anyMatch(ticket -> !"CANCELLED".equals(ticket.status()));
    }

    public boolean hasHolds() {
        return liveHold || tickets.stream().anyMatch(ticket -> "PENDING".equals(ticket.status()));
    }

    public void requireClosable() {
        if (hasHolds() || hasActiveTickets()) {
            throw new BusinessConflictException("Release held seats and cancel active tickets first.");
        }
        if (tickets.stream().anyMatch(Ticket::needsRefundReview)) {
            throw new BusinessConflictException("Settle or reconcile cancelled ticket refunds first.");
        }
    }

    public void requireCompatibleBus(Trip trip, Bus next) {
        if (!hasHistory()) return;
        Bus old = trip.getBus();
        if (old.getSeatCount() != next.getSeatCount()
                || !old.getSeatLayoutVersion().equals(next.getSeatLayoutVersion())) {
            throw new BusinessConflictException("Ticket history requires the same capacity and seat layout.");
        }
        if (tickets.isEmpty()) throw new BusinessConflictException("Ticket history is missing for occupied seats.");
        for (Ticket ticket : tickets) {
            if (ticket.seats() == null || ticket.seats().isBlank()) {
                throw new BusinessConflictException("The original seats of this ticket cannot be verified.");
            }
            for (String seat : ticket.seats().split(",")) {
                if (!TripSeats.contains(next, seat)) {
                    throw new BusinessConflictException("Replacement bus does not contain historical seat " + seat);
                }
            }
        }
    }
}
