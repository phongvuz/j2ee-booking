package com.nhom.booking.dtos.common;

public record ApiResponse<T>(int status, T data) {
}
