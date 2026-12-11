package com.example.finwalletapplication.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordEncoderConfigTest {

    private static final String PASSWORD = "TestPassword123!";

    private final PasswordEncoder passwordEncoder = new PasswordEncoderConfig().passwordEncoder();

    @Test
    void encodesPasswordWithBCrypt() {
        assertInstanceOf(BCryptPasswordEncoder.class, passwordEncoder);
        String hash = passwordEncoder.encode(PASSWORD);

        assertNotNull(hash);
        assertFalse(hash.isBlank());
    }

    @Test
    void hashDiffersFromOriginalPassword() {
        assertNotEquals(PASSWORD, passwordEncoder.encode(PASSWORD));
    }

    @Test
    void matchesCorrectPassword() {
        String hash = passwordEncoder.encode(PASSWORD);

        assertTrue(passwordEncoder.matches(PASSWORD, hash));
    }

    @Test
    void rejectsIncorrectPassword() {
        String hash = passwordEncoder.encode(PASSWORD);

        assertFalse(passwordEncoder.matches("WrongPassword123!", hash));
    }
}
