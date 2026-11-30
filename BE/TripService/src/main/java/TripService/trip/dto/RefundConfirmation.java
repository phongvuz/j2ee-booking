package TripService.trip.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefundConfirmation(@NotBlank @Size(max = 120) String reference) {}
