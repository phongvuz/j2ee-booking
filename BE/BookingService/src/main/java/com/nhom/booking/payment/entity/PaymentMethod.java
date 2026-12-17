package com.nhom.booking.payment.entity;

public enum PaymentMethod {
    VNPAY, CASH, BANK_TRANSFER, DEMO;

    public boolean isCounterMethod() {
        return this == CASH || this == BANK_TRANSFER;
    }
}
