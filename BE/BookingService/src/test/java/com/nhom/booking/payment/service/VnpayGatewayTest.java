package com.nhom.booking.payment.service;

import com.nhom.booking.payment.entity.VnpayAttempt;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VnpayGatewayTest {
    @Test
    void rejectsReturnUrlOnPaymentGatewayHost() {
        URI checkoutUrl = URI.create("https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html");
        var config = new VnpayProperties("TESTSHOP", "test-only-secret", checkoutUrl, checkoutUrl);
        var clock = Clock.systemUTC();
        var gateway = new VnpayGateway(config, clock);
        var now = clock.instant();
        var attempt = new VnpayAttempt("a".repeat(32), 1L, 30_000_000, now.plusSeconds(60), 0);

        var error = assertThrows(ResponseStatusException.class,
                () -> gateway.checkoutUrl(attempt, "NHAXE-TEST", "127.0.0.1", now));
        assertEquals("VNPAY_RETURN_URL phải trỏ tới trang kết quả của website đặt vé.", error.getReason());
    }
}
