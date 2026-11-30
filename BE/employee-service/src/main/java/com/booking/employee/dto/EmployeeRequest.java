package com.booking.employee.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record EmployeeRequest(
        @NotBlank(message = "phải có nội dung.")
        @Pattern(regexp = "[^\\x00]{0,20}", message = "tối đa 20 ký tự và không được chứa ký tự NUL.") String msnv,
        @NotBlank(message = "phải có nội dung.")
        @Pattern(regexp = "[^\\x00]{0,150}", message = "tối đa 150 ký tự và không được chứa ký tự NUL.") String name,
        @NotBlank(message = "phải có nội dung.")
        @Pattern(regexp = "[^\\x00]{0,50}", message = "tối đa 50 ký tự và không được chứa ký tự NUL.") String role,
        @NotBlank(message = "phải có nội dung.")
        @Pattern(regexp = "[^\\x00]{0,20}", message = "tối đa 20 ký tự và không được chứa ký tự NUL.") String phone) {
}
