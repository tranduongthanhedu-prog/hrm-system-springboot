package com.example.hrm.util;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

public final class PasswordUtil {

    public static final int MIN_PASSWORD_LENGTH = 6;

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();
    private static final Pattern BCRYPT_PATTERN = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    private PasswordUtil() {
    }

    public static boolean isValidLength(String rawPassword) {
        return rawPassword != null
                && rawPassword.length() >= MIN_PASSWORD_LENGTH
                && !rawPassword.isBlank();
    }

    public static String encode(String rawPassword) {
        return ENCODER.encode(rawPassword);
    }

    public static boolean isBcryptHash(String storedPassword) {
        return storedPassword != null && BCRYPT_PATTERN.matcher(storedPassword).matches();
    }

    public static boolean matches(String rawPassword, String storedPassword) {
        if (rawPassword == null || storedPassword == null) {
            return false;
        }
        if (isBcryptHash(storedPassword)) {
            return ENCODER.matches(rawPassword, storedPassword);
        }
        // Tương thích ngược với mật khẩu mẫu dạng plain-text trong DB (so sánh constant-time)
        return MessageDigest.isEqual(
                rawPassword.getBytes(StandardCharsets.UTF_8),
                storedPassword.getBytes(StandardCharsets.UTF_8)
        );
    }
}
