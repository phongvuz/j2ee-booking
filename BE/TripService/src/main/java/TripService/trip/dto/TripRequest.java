package TripService.trip.dto;

import jakarta.validation.constraints.DecimalMin;
import TripService.trip.entity.TripStatus;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public record TripRequest(
        @NotBlank(message = "Vui lòng nhập mã chuyến.") @Size(max = 20, message = "Mã chuyến không quá 20 ký tự.") String tripCode,
        @NotNull(message = "Vui lòng chọn xe.") @Positive(message = "Mã xe không hợp lệ.") Long busId,
        @NotBlank(message = "Vui lòng chọn điểm khởi hành.") @Size(max = 100, message = "Điểm khởi hành không quá 100 ký tự.") String departure,
        @NotBlank(message = "Vui lòng chọn điểm đến.") @Size(max = 100, message = "Điểm đến không quá 100 ký tự.") String destination,
        @NotNull(message = "Vui lòng chọn ngày xuất bến.") LocalDate departureDate,
        @NotNull(message = "Vui lòng chọn giờ xuất bến.") LocalTime departureTime,
        @NotNull(message = "Vui lòng nhập giá vé.") @DecimalMin(value = "0.00", message = "Giá vé không được âm.")
        @Digits(integer = 10, fraction = 2, message = "Giá vé chỉ được có tối đa 10 chữ số phần nguyên và 2 chữ số thập phân.") BigDecimal price,
        TripStatus status, @Positive(message = "Mã tài xế không hợp lệ.") Long driverId, java.time.Instant endsAt) {

    public TripRequest {
        tripCode = tripCode == null ? null : tripCode.strip();
        departure = departure == null ? null : departure.strip();
        destination = destination == null ? null : destination.strip();
    }
}
