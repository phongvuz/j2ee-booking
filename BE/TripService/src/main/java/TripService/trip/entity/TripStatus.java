package TripService.trip.entity;

public enum TripStatus {
    DRAFT, OPEN, DEPARTED, COMPLETED, CANCELLING, CANCELLED;

    public boolean allows(TripStatus next) {
        if (this == next) return true;
        return switch (this) {
            case DRAFT -> next == OPEN || next == CANCELLED;
            case OPEN -> next == DRAFT || next == DEPARTED || next == CANCELLING || next == CANCELLED;
            case DEPARTED -> next == COMPLETED;
            case CANCELLING -> next == CANCELLED;
            case COMPLETED, CANCELLED -> false;
        };
    }

    public boolean locksItinerary() {
        return this == DEPARTED || this == COMPLETED || this == CANCELLING || this == CANCELLED;
    }
}
