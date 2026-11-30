package com.booking.employee.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

public record EmployeeRequest(
        @NotBlank @Pattern(regexp = "[^\\x00]{1,20}", message = "phải hợp lệ và tối đa 20 ký tự") String msnv,
        @NotBlank @Pattern(regexp = "[^\\x00]{1,150}", message = "phải hợp lệ và tối đa 150 ký tự") String name,
        @NotBlank @Pattern(regexp = "[^\\x00]{1,50}", message = "phải hợp lệ và tối đa 50 ký tự") String role,
        @NotBlank @Pattern(regexp = "[^\\x00]{1,20}", message = "phải hợp lệ và tối đa 20 ký tự") String phone, String email,
        String department, String avatar, String identityCard, String address, java.time.LocalDate startDate) {

    public EmployeeRequest {
        msnv = trim(msnv);
        name = trim(name);
        role = trim(role);
        phone = trim(phone);
    }

    private static String trim(String value) { return value == null ? null : value.strip(); }

    public void validate() {
        requireText("msnv", msnv, 20);
        requireText("name", name, 150);
        requireText("role", role, 50);
        requireText("phone", phone, 20);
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
