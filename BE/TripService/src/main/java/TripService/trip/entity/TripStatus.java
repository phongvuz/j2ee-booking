package TripService.trip.entity;

public enum TripStatus {
    DRAFT, OPEN, DEPARTED, COMPLETED, CANCELLED;

    public boolean allows(TripStatus next) {
        if (this == next) return true;
        return switch (this) {
            case DRAFT -> next == OPEN || next == CANCELLED;
            case OPEN -> next == DRAFT || next == DEPARTED || next == CANCELLED;
            case DEPARTED -> next == COMPLETED;
            case COMPLETED, CANCELLED -> false;
        };
    }

    public boolean locksItinerary() {
        return this == DEPARTED || this == COMPLETED || this == CANCELLED;
    }
}
