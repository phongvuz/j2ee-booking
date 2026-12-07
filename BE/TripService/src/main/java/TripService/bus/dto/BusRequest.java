package TripService.bus.dto;

import TripService.bus.entity.BusStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record BusRequest(
        @NotBlank(message = "Vui lòng nhập mã xe.") @Size(max = 20, message = "Mã xe không quá 20 ký tự.") String busCode,
        @NotBlank(message = "Vui lòng nhập biển số xe.") @Size(max = 20, message = "Biển số xe không quá 20 ký tự.") String plateNumber,
        @NotBlank(message = "Vui lòng nhập loại xe.") @Size(max = 100, message = "Loại xe không quá 100 ký tự.") String type,
        @NotNull(message = "Vui lòng nhập số ghế.") @Positive(message = "Số ghế phải lớn hơn 0.") Integer seatCount,
        @NotNull(message = "Vui lòng chọn trạng thái xe.") BusStatus status) {

    public BusRequest {
        busCode = busCode == null ? null : busCode.strip();
        plateNumber = plateNumber == null ? null : plateNumber.strip();
        type = type == null ? null : type.strip();
    }
}
