package com.zhibo.parking.security;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public final class PasswordUtil {

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();

    private PasswordUtil() {
    }

    public static String hash(String password) {
        return ENCODER.encode(password);
    }

    public static boolean verify(String password, String encoded) {
        if (password == null || encoded == null) {
            return false;
        }
        try {
            return ENCODER.matches(password, encoded);
        } catch (Exception error) {
            return false;
        }
    }
}
