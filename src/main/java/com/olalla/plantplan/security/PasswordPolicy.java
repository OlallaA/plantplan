package com.olalla.plantplan.security;

import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {
    public static final int MIN_LENGTH = 15;
    public static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    public static void validateNewPassword(String password) {
        if (password.isBlank() || password.codePointCount(0, password.length()) < MIN_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("La contrasena debe tener al menos 15 caracteres y un maximo de 72 bytes");
        }
    }
}
