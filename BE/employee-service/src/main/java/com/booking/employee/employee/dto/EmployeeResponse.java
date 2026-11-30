package com.booking.employee.employee.dto;

import com.booking.employee.employee.entity.EmployeeStatus;
import java.time.Instant;
import java.time.LocalDate;

public record EmployeeResponse(Long id, String msnv, String name, String role, String phone, EmployeeStatus status,
                               String email, String department, String avatar, String identityCard, String address,
                               LocalDate startDate, Instant createdAt) {
}
