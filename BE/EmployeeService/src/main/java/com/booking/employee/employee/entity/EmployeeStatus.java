package com.booking.employee.employee.entity;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum EmployeeStatus {
    WORKING,
    ON_LEAVE,
    RESIGNED;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static EmployeeStatus fromJson(String status) {
        return valueOf(status);
    }
}
