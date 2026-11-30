package TripService.trip.dto;

import TripService.trip.entity.TripStatus;
import jakarta.validation.constraints.NotNull;

public record TripStatusRequest(@NotNull TripStatus status) {}
