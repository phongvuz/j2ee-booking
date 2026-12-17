package com.nhom.booking.payment.dto;

import com.nhom.booking.payment.entity.PaymentMethod;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

public record RefundConfirmationRequest(
        @NotNull PaymentMethod method,
        @NotNull @AssertTrue(message = "Cần xác nhận đã hoàn tiền thực tế.") Boolean actuallyRefunded
) {
}
