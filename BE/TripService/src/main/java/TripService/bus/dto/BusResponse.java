package TripService.bus.dto;

import TripService.bus.entity.BusStatus;
import java.time.Instant;

public record BusResponse(Long id, String busCode, String plateNumber, String type,
        int seatCount, BusStatus status, Instant createdAt) {
}
