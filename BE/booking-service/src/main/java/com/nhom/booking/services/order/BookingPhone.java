package com.nhom.booking.services.order;

public final class BookingPhone {

    private BookingPhone() {
    }

    public static String normalize(String phone) {
        if (phone == null || !phone.trim().matches("(0|\\+84)[0-9]{9}")) {
            return null;
        }
        String trimmed = phone.trim();
        return trimmed.startsWith("+84") ? "0" + trimmed.substring(3) : trimmed;
    }
}
