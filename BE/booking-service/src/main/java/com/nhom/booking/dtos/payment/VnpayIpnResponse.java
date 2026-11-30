package com.nhom.booking.dtos.payment;

import com.fasterxml.jackson.annotation.JsonProperty;

public record VnpayIpnResponse(@JsonProperty("RspCode") String code, @JsonProperty("Message") String message) {

    public static final VnpayIpnResponse ACCEPTED = new VnpayIpnResponse("00", "Confirm Success");
    public static final VnpayIpnResponse NOT_FOUND = new VnpayIpnResponse("01", "Order not found");
    public static final VnpayIpnResponse DUPLICATE = new VnpayIpnResponse("02", "Order already confirmed");
    public static final VnpayIpnResponse AMOUNT_MISMATCH = new VnpayIpnResponse("04", "Invalid amount");
    public static final VnpayIpnResponse INVALID_SIGNATURE = new VnpayIpnResponse("97", "Invalid signature");
    public static final VnpayIpnResponse ERROR = new VnpayIpnResponse("99", "Unknown error");
}
