package com.nhom.booking.dtos.payment;

import com.nhom.booking.entities.PaymentMethod;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

public record RefundConfirmationRequest(
        @NotNull PaymentMethod method,
        @NotNull @AssertTrue(message = "Cần xác nhận đã hoàn tiền thực tế.") Boolean actuallyRefunded
) {
}
