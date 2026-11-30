package com.nhom.booking.common.dto;

public record ApiResponse<T>(int status, T data) {
}
