package com.booking.employee.employee.dto;

import com.booking.employee.employee.entity.EmployeeStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

public record EmployeeRequest(
        @NotBlank(message = "phải có nội dung.")
        @Pattern(regexp = "[^\\x00]{0,20}", message = "tối đa 20 ký tự và không được chứa ký tự NUL.") String msnv,
        @NotBlank(message = "phải có nội dung.")
        @Pattern(regexp = "[^\\x00]{0,150}", message = "tối đa 150 ký tự và không được chứa ký tự NUL.") String name,
        @NotBlank(message = "phải có nội dung.")
        @Pattern(regexp = "[^\\x00]{0,50}", message = "tối đa 50 ký tự và không được chứa ký tự NUL.") String role,
        @NotBlank(message = "phải có nội dung.")
        @Pattern(regexp = "[^\\x00]{0,20}", message = "tối đa 20 ký tự và không được chứa ký tự NUL.") String phone,
        String email, String department, String avatar, String identityCard, String address, LocalDate startDate,
        EmployeeStatus status) {

    public EmployeeRequest {
        msnv = trim(msnv);
        name = trim(name);
        role = trim(role);
        phone = trim(phone);
    }

    private static String trim(String value) { return value == null ? null : value.strip(); }

    public void validate() {
        optionalText("email", email, 254);
        optionalText("department", department, 100);
        optionalText("identityCard", identityCard, 40);
        optionalText("address", address, 300);
        if (email != null && !email.isBlank() && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email không hợp lệ.");
        }
    }

    private static void optionalText(String field, String value, int maxLength) {
        if (value != null && !value.isEmpty()) requireText(field, value, maxLength);
    }

    private static void requireText(String field, String value, int maxLength) {
        if (!StringUtils.hasText(value) || value.indexOf('\0') >= 0
                || value.codePointCount(0, value.length()) > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " phải có nội dung hợp lệ và dài tối đa " + maxLength + " ký tự.");
        }
    }
}
