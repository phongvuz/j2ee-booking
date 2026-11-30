package com.booking.employee.dto;

import com.booking.employee.model.EmployeeStatus;

public record EmployeeResponse(Long id, String msnv, String name, String role, String phone, EmployeeStatus status) {
}
