package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.example.finwalletapplication.auth.service.RefreshTokenRotationStatus.REUSE_DETECTED;
import static com.example.finwalletapplication.auth.service.RefreshTokenRotationStatus.SUCCESS;
import static org.junit.jupiter.api.Assertions.*;

class RefreshTokenRotationResultTest {
    private static final String REFRESH_TOKEN = "sensitive-refresh-token";
    private final User user = new User("test@example.com", "0901234567");

    @Test
    void successReturnsValidResult() {
        RefreshTokenRotationResult result = RefreshTokenRotationResult.success(user, REFRESH_TOKEN);

        assertEquals(SUCCESS, result.status());
        assertSame(user, result.user());
        assertEquals(REFRESH_TOKEN, result.refreshToken());
    }

    @Test
    void reuseDetectedReturnsValidResult() {
        RefreshTokenRotationResult result = RefreshTokenRotationResult.reuseDetected();

        assertEquals(REUSE_DETECTED, result.status());
        assertNull(result.user());
        assertNull(result.refreshToken());
    }

    @Test
    void constructorFailsWhenStatusIsNull() {
        NullPointerException exception = assertThrowsExactly(NullPointerException.class,
                () -> new RefreshTokenRotationResult(null, user, REFRESH_TOKEN));

        assertEquals("status must not be null", exception.getMessage());
    }

    @Test
    void constructorFailsWhenSuccessUserIsNull() {
        NullPointerException exception = assertThrowsExactly(NullPointerException.class,
                () -> new RefreshTokenRotationResult(SUCCESS, null, REFRESH_TOKEN));

        assertEquals("user must not be null for SUCCESS", exception.getMessage());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "  \t\n"})
    void constructorFailsWhenSuccessRefreshTokenIsNullOrBlank(String refreshToken) {
        IllegalArgumentException exception = assertThrowsExactly(IllegalArgumentException.class,
                () -> new RefreshTokenRotationResult(SUCCESS, user, refreshToken));

        assertEquals("refreshToken must not be null or blank for SUCCESS", exception.getMessage());
    }

    @Test
    void constructorFailsWhenReuseDetectedHasUser() {
        IllegalArgumentException exception = assertThrowsExactly(IllegalArgumentException.class,
                () -> new RefreshTokenRotationResult(REUSE_DETECTED, user, null));

        assertEquals("user and refreshToken must both be null for REUSE_DETECTED", exception.getMessage());
    }

    @Test
    void constructorFailsWhenReuseDetectedHasRefreshToken() {
        IllegalArgumentException exception = assertThrowsExactly(IllegalArgumentException.class,
                () -> new RefreshTokenRotationResult(REUSE_DETECTED, null, REFRESH_TOKEN));

        assertEquals("user and refreshToken must both be null for REUSE_DETECTED", exception.getMessage());
    }

    @Test
    void toStringDoesNotExposeSensitiveData() {
        RefreshTokenRotationResult result = RefreshTokenRotationResult.success(user, REFRESH_TOKEN);

        assertEquals("RefreshTokenRotationResult[status=SUCCESS]", result.toString());
    }

    @Test
    void toStringReturnsReuseDetectedStatus() {
        RefreshTokenRotationResult result = RefreshTokenRotationResult.reuseDetected();

        assertEquals("RefreshTokenRotationResult[status=REUSE_DETECTED]", result.toString());
    }
}
