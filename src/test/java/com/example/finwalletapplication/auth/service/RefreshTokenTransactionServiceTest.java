package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.auth.dto.LoginResponse;
import com.example.finwalletapplication.common.config.JwtProperties;
import com.example.finwalletapplication.common.exception.InvalidRefreshTokenException;
import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenTransactionServiceTest {

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private JwtService jwtService;

    @Mock
    private JwtProperties jwtProperties;

    @InjectMocks
    private RefreshTokenTransactionService
            refreshTokenTransactionService;

    @Test
    void executeRefreshSuccessfully() {
        // Arrange
        User user = new User("test@example.com", "0901234567");
        String rawToken = "old-refresh-token";
        String newRefreshToken = "new-refresh-token";
        String accessToken = "new-access-token";
        when(refreshTokenService.rotateRefreshToken(rawToken))
                .thenReturn(RefreshTokenRotationResult.success(user, newRefreshToken));
        when(jwtService.generateAccessToken(user)).thenReturn(accessToken);
        when(jwtProperties.getAccessTokenExpiration()).thenReturn(900_000L);
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(604_800_000L);

        // Act
        RefreshTokenTransactionResult result = refreshTokenTransactionService.executeRefresh(rawToken);

        // Assert
        assertNotNull(result);
        assertEquals(RefreshTokenRotationStatus.SUCCESS, result.status());
        LoginResponse response = result.response();
        assertNotNull(response);
        assertEquals(accessToken, response.getAccessToken());
        assertEquals(newRefreshToken, response.getRefreshToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(900L, response.getExpiresIn());
        assertEquals(604_800L, response.getRefreshTokenExpiresIn());

        verify(refreshTokenService).rotateRefreshToken(rawToken);
        verify(jwtService).generateAccessToken(user);
        verify(jwtProperties).getAccessTokenExpiration();
        verify(jwtProperties).getRefreshTokenExpiration();
        verifyNoMoreInteractions(refreshTokenService, jwtService, jwtProperties);
    }

    @Test
    void executeRefreshWhenTokenReused() {
        String rawToken = "reused-refresh-token";
        when(refreshTokenService.rotateRefreshToken(rawToken))
                .thenReturn(RefreshTokenRotationResult.reuseDetected());

        RefreshTokenTransactionResult result = refreshTokenTransactionService.executeRefresh(rawToken);

        assertNotNull(result);
        assertEquals(RefreshTokenRotationStatus.REUSE_DETECTED, result.status());
        assertNull(result.response());
        verify(refreshTokenService).rotateRefreshToken(rawToken);
        verifyNoMoreInteractions(refreshTokenService);
        verifyNoInteractions(jwtService, jwtProperties);
    }

    @Test
    void executeRefreshWhenRotationFails() {
        String rawToken = "invalid-refresh-token";
        InvalidRefreshTokenException failure = new InvalidRefreshTokenException("Refresh token not found");
        when(refreshTokenService.rotateRefreshToken(rawToken)).thenThrow(failure);

        InvalidRefreshTokenException exception = assertThrows(InvalidRefreshTokenException.class,
                () -> refreshTokenTransactionService.executeRefresh(rawToken));

        assertSame(failure, exception);
        verify(refreshTokenService).rotateRefreshToken(rawToken);
        verifyNoMoreInteractions(refreshTokenService);
        verifyNoInteractions(jwtService, jwtProperties);
    }

    @Test
    void executeRefreshWhenAccessTokenGenerationFails() {
        User user = new User("test@example.com", "0901234567");
        String rawToken = "old-refresh-token";
        when(refreshTokenService.rotateRefreshToken(rawToken))
                .thenReturn(RefreshTokenRotationResult.success(user, "new-refresh-token"));
        RuntimeException failure = new RuntimeException("Access token generation failed");
        when(jwtService.generateAccessToken(user)).thenThrow(failure);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenTransactionService.executeRefresh(rawToken));

        assertSame(failure, exception);
        verify(refreshTokenService).rotateRefreshToken(rawToken);
        verify(jwtService).generateAccessToken(user);
        verifyNoMoreInteractions(refreshTokenService, jwtService);
        verifyNoInteractions(jwtProperties);
    }
}
