package com.nhom.booking.payment.service;

import com.nhom.booking.payment.entity.VnpayAttempt;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class VnpayGateway {

    static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("uuuuMMddHHmmss").withResolverStyle(ResolverStyle.STRICT);

    private final VnpayProperties config;
    private final Clock clock;

    public String checkoutUrl(VnpayAttempt attempt, String pnr, String ipAddress, Instant now) {
        requireConfiguration();
        URI paymentUrl = config.paymentUrl();
        if (!validWebUrl(paymentUrl) || !"https".equalsIgnoreCase(paymentUrl.getScheme())
                || paymentUrl.getRawQuery() != null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "URL thanh toán VNPay Sandbox không hợp lệ.");
        }
        URI returnUrl = config.returnUrl();
        if (paymentUrl.getHost().equalsIgnoreCase(returnUrl.getHost())) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "VNPAY_RETURN_URL phải trỏ tới trang kết quả của website đặt vé.");
        }
        var fields = Map.ofEntries(
                Map.entry("vnp_Version", "2.1.0"),
                Map.entry("vnp_Command", "pay"),
                Map.entry("vnp_TmnCode", config.tmnCode()),
                Map.entry("vnp_Amount", Long.toString(attempt.getAmount())),
                Map.entry("vnp_CreateDate", DATE_FORMAT.format(now.atZone(clock.getZone()))),
                Map.entry("vnp_CurrCode", "VND"),
                Map.entry("vnp_ExpireDate", DATE_FORMAT.format(attempt.getExpiresAt().atZone(clock.getZone()))),
                Map.entry("vnp_IpAddr", ipAddress),
                Map.entry("vnp_Locale", "vn"),
                Map.entry("vnp_OrderInfo", "Thanh toan don " + pnr.replaceAll("[^A-Za-z0-9]", "")),
                Map.entry("vnp_OrderType", "other"),
                Map.entry("vnp_ReturnUrl", returnUrl.toASCIIString()),
                Map.entry("vnp_TxnRef", attempt.getReference()));
        String query = encodeFields(fields);
        return paymentUrl.toASCIIString() + "?" + query + "&vnp_SecureHash=" + HexFormat.of().formatHex(sign(query));
    }

    /** Trả các trường đã được xác thực, hoặc map rỗng nếu chữ ký hay mã merchant sai. */
    public Map<String, String> verify(MultiValueMap<String, String> parameters) {
        requireConfiguration();
        Map<String, String> fields = new TreeMap<>();
        for (var entry : parameters.entrySet()) {
            if (!entry.getKey().startsWith("vnp_")) continue;
            if (entry.getValue().size() != 1) return Map.of();
            fields.put(entry.getKey(), entry.getValue().get(0));
        }
        String hash = fields.remove("vnp_SecureHash");
        fields.remove("vnp_SecureHashType");
        if (hash == null || !hash.matches("[0-9a-fA-F]{128}") || !config.tmnCode().equals(fields.get("vnp_TmnCode"))) {
            return Map.of();
        }
        if (!MessageDigest.isEqual(sign(encodeFields(fields)), HexFormat.of().parseHex(hash))) {
            return Map.of();
        }
        return fields;
    }

    private void requireConfiguration() {
        if (config.tmnCode() == null || config.tmnCode().isBlank()
                || config.hashSecret() == null || config.hashSecret().isBlank()
                || !validWebUrl(config.returnUrl())) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình VNPay Sandbox.");
        }
    }

    private boolean validWebUrl(URI url) {
        if (url == null || url.getHost() == null || url.getUserInfo() != null || url.getFragment() != null) return false;
        if ("https".equalsIgnoreCase(url.getScheme())) return true;
        // Return URL do trình duyệt mở. Chỉ cho phép HTTP loopback khi chạy Sandbox cục bộ.
        return "http".equalsIgnoreCase(url.getScheme())
                && ("localhost".equalsIgnoreCase(url.getHost()) || "127.0.0.1".equals(url.getHost()));
    }

    private String encodeFields(Map<String, String> fields) {
        return new TreeMap<>(fields).entrySet().stream()
                .filter(field -> !field.getValue().isEmpty())
                .map(field -> URLEncoder.encode(field.getKey(), StandardCharsets.UTF_8)
                        + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private byte[] sign(String query) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(config.hashSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return mac.doFinal(query.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Không thể tạo chữ ký VNPay.", exception);
        }
    }
}
