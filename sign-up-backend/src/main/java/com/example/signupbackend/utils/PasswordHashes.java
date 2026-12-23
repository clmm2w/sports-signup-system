package com.example.signupbackend.utils;

import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/** Versioned password storage that can still verify existing, unmarked plaintext records. */
public final class PasswordHashes {
    private static final String PREFIX = "{pbkdf2-sha256-v1}";
    // Keep the encoded input nonempty even for legacy empty passwords. Never trim or truncate it.
    private static final String INPUT_PREFIX = "sports-registration-password-v1:";
    private static final Pbkdf2PasswordEncoder ENCODER = createEncoder();

    private PasswordHashes() {}

    private static Pbkdf2PasswordEncoder createEncoder() {
        Pbkdf2PasswordEncoder encoder = new Pbkdf2PasswordEncoder("", 16, 600_000,
                Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
        encoder.setEncodeHashAsBase64(true);
        return encoder;
    }

    public static String encode(String password) {
        if (password == null) throw new IllegalArgumentException("密码不能为空");
        // 16 bytes of salt + 32 bytes of derived key => 64 Base64 characters; total stays below VARCHAR(100).
        return PREFIX + ENCODER.encode(INPUT_PREFIX + password);
    }

    public static boolean isEncoded(String storedPassword) {
        return storedPassword != null && storedPassword.startsWith(PREFIX);
    }

    public static boolean matches(String password, String storedPassword) {
        if (password == null || storedPassword == null) return false;
        if (!isEncoded(storedPassword)) {
            return MessageDigest.isEqual(password.getBytes(StandardCharsets.UTF_8),
                    storedPassword.getBytes(StandardCharsets.UTF_8));
        }
        String encoded = storedPassword.substring(PREFIX.length());
        try {
            if (Base64.getDecoder().decode(encoded).length != 48) return false;
            return ENCODER.matches(INPUT_PREFIX + password, encoded);
        } catch (IllegalArgumentException exception) {
            // A marked but malformed record must never fall back to plaintext comparison.
            return false;
        }
    }
}
