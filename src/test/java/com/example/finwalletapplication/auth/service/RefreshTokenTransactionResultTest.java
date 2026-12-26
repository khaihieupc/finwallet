package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.auth.dto.LoginResponse;
import org.junit.jupiter.api.Test;

import static com.example.finwalletapplication.auth.service.RefreshTokenRotationStatus.REUSE_DETECTED;
import static com.example.finwalletapplication.auth.service.RefreshTokenRotationStatus.SUCCESS;
import static org.junit.jupiter.api.Assertions.*;

class RefreshTokenTransactionResultTest {
    private final LoginResponse response = new LoginResponse(
            "sensitive-access-token", "sensitive-refresh-token", "Bearer", 900L, 604800L);

    @Test
    void successReturnsValidResult() {
        RefreshTokenTransactionResult result = RefreshTokenTransactionResult.success(response);

        assertEquals(SUCCESS, result.status());
        assertSame(response, result.response());
    }

    @Test
    void reuseDetectedReturnsValidResult() {
        RefreshTokenTransactionResult result = RefreshTokenTransactionResult.reuseDetected();

        assertEquals(REUSE_DETECTED, result.status());
        assertNull(result.response());
    }

    @Test
    void constructorFailsWhenStatusIsNull() {
        NullPointerException exception = assertThrowsExactly(NullPointerException.class,
                () -> new RefreshTokenTransactionResult(null, response));

        assertEquals("status must not be null", exception.getMessage());
    }

    @Test
    void constructorFailsWhenSuccessResponseIsNull() {
        NullPointerException exception = assertThrowsExactly(NullPointerException.class,
                () -> new RefreshTokenTransactionResult(SUCCESS, null));

        assertEquals("response must not be null for SUCCESS", exception.getMessage());
    }

    @Test
    void constructorFailsWhenReuseDetectedHasResponse() {
        IllegalArgumentException exception = assertThrowsExactly(IllegalArgumentException.class,
                () -> new RefreshTokenTransactionResult(REUSE_DETECTED, response));

        assertEquals("response must be null for REUSE_DETECTED", exception.getMessage());
    }

    @Test
    void toStringDoesNotExposeSensitiveData() {
        String output = RefreshTokenTransactionResult.success(response).toString();

        assertFalse(output.contains(response.getAccessToken()));
        assertFalse(output.contains(response.getRefreshToken()));
        assertEquals("RefreshTokenTransactionResult[status=SUCCESS]", output);
    }

    @Test
    void toStringReturnsReuseDetectedStatus() {
        RefreshTokenTransactionResult result = RefreshTokenTransactionResult.reuseDetected();

        assertEquals("RefreshTokenTransactionResult[status=REUSE_DETECTED]", result.toString());
    }
}
