package AuthService.account.google;

import java.io.Serializable;

/** Chỉ lưu tạm trong HttpSession khi đi qua Google; đây không phải phiên đăng nhập ứng dụng. */
public record GoogleLoginContext(Long linkUserId, String codeChallenge) implements Serializable {
    public static final String SESSION_ATTRIBUTE = "googleLoginContext";
}
