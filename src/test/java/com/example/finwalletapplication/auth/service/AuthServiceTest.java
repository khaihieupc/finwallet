package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.auth.dto.LoginRequest;
import com.example.finwalletapplication.auth.dto.LoginResponse;
import com.example.finwalletapplication.auth.dto.LogoutRequest;
import com.example.finwalletapplication.auth.dto.RefreshTokenRequest;
import com.example.finwalletapplication.common.config.JwtProperties;
import com.example.finwalletapplication.common.exception.InvalidCredentialsException;
import com.example.finwalletapplication.common.exception.InvalidRefreshTokenException;
import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;


import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    private static final String EMAIL = "test@gmail.com";
    private static final String PASSWORD = "test";
    private static final String PASSWORD_HASH = "hashed-password";

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @Mock
    private JwtProperties jwtProperties;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private RefreshTokenTransactionService refreshTokenTransactionService;
    @InjectMocks
    private AuthService authService;

    @Test
    void loginSuccessfully() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(PASSWORD_HASH);
        String accessToken = "access-token";
        String refreshToken = "refresh-token";
        long expirationMillis = 900_000L;
        long refreshTokenExpirationMillis = 604_800_000L;

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn(accessToken);
        when(jwtProperties.getAccessTokenExpiration()).thenReturn(expirationMillis);
        when(refreshTokenService.createRefreshToken(user)).thenReturn(refreshToken);
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(refreshTokenExpirationMillis);

        LoginResponse response = authService.login(loginRequest);

        assertNotNull(response);
        assertEquals(accessToken, response.getAccessToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(900L, response.getExpiresIn());
        verify(userRepository).findByEmail(EMAIL);
        verify(passwordEncoder).matches(PASSWORD, PASSWORD_HASH);
        verify(jwtService).generateAccessToken(user);
        verify(jwtProperties).getAccessTokenExpiration();

        assertEquals(refreshToken, response.getRefreshToken());
        assertEquals(604_800L, response.getRefreshTokenExpiresIn());
        verify(refreshTokenService, times(1)).createRefreshToken(user);
        verify(jwtProperties, times(1)).getRefreshTokenExpiration();


    }

    @Test
    void loginFailsWhenEmailNotFound() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.empty());
        InvalidCredentialsException exception = assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(loginRequest)
        );

        assertEquals(
                "Email hoặc mật khẩu không chính xác.",
                exception.getMessage()
        );
        verify(userRepository).findByEmail(EMAIL);
        verifyNoInteractions(passwordEncoder, jwtService, refreshTokenService, jwtProperties);
    }

    @Test
    void loginFailsWhenPasswordIncorrect() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(PASSWORD_HASH);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(false);
        InvalidCredentialsException exception = assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(loginRequest)
        );

        assertEquals(
                "Email hoặc mật khẩu không chính xác.",
                exception.getMessage()
        );
        verify(userRepository).findByEmail(EMAIL);
        verify(passwordEncoder).matches(PASSWORD, PASSWORD_HASH);
        verifyNoInteractions(jwtService, refreshTokenService, jwtProperties);
    }

    @Test
    void loginFailsWhenUserLocked() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(PASSWORD_HASH);
        ReflectionTestUtils.setField(user, "status", UserStatus.LOCKED);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(true);

        assertThrows(
                InvalidCredentialsException.class, () -> authService.login(loginRequest));
        verify(userRepository).findByEmail(EMAIL);
        verify(passwordEncoder).matches(PASSWORD, PASSWORD_HASH);
        verifyNoInteractions(jwtService, refreshTokenService, jwtProperties);
    }

    @Test
    void loginFailsWhenPasswordHashIsNull() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(null);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        assertThrows(
                InvalidCredentialsException.class, () -> authService.login(loginRequest));
        verify(userRepository).findByEmail(EMAIL);
        verifyNoInteractions(passwordEncoder, jwtService, refreshTokenService, jwtProperties);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "  \t\n"})
    void loginFailsWhenPasswordHashIsBlank(String passwordHash) {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(passwordHash);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        InvalidCredentialsException exception = assertThrows(InvalidCredentialsException.class,
                () -> authService.login(loginRequest));

        assertEquals("Email hoặc mật khẩu không chính xác.", exception.getMessage());
        verify(userRepository).findByEmail(EMAIL);
        verifyNoInteractions(passwordEncoder, jwtService, refreshTokenService, jwtProperties);
    }

    @Test
    void loginFailsWhenAccessTokenGenerationFails() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = stubValidCredentials();
        RuntimeException failure = new RuntimeException("Access token generation failed");
        when(jwtService.generateAccessToken(user)).thenThrow(failure);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> authService.login(loginRequest));

        assertSame(failure, exception);
        verify(userRepository).findByEmail(EMAIL);
        verify(passwordEncoder).matches(PASSWORD, PASSWORD_HASH);
        verify(jwtService).generateAccessToken(user);
        verifyNoInteractions(refreshTokenService, jwtProperties);
    }

    @Test
    void loginFailsWhenRefreshTokenCreationFails() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = stubValidCredentials();
        RuntimeException failure = new RuntimeException("Refresh token creation failed");
        when(jwtService.generateAccessToken(user)).thenReturn("access-token");
        when(refreshTokenService.createRefreshToken(user)).thenThrow(failure);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> authService.login(loginRequest));

        assertSame(failure, exception);
        verify(userRepository).findByEmail(EMAIL);
        verify(passwordEncoder).matches(PASSWORD, PASSWORD_HASH);
        verify(jwtService).generateAccessToken(user);
        verify(refreshTokenService).createRefreshToken(user);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void refreshSuccessfully() {
        String rawToken = "old-refresh-token";
        RefreshTokenRequest request = new RefreshTokenRequest(rawToken);
        LoginResponse expected = new LoginResponse("access-token", "new-refresh-token", "Bearer", 900L, 604_800L);
        when(refreshTokenTransactionService.executeRefresh(rawToken))
                .thenReturn(RefreshTokenTransactionResult.success(expected));

        LoginResponse response = authService.refresh(request);

        assertSame(expected, response);
        verifyRefreshInteractions(rawToken);
    }

    @Test
    void refreshWhenTokenReused() {
        String rawToken = "reused-refresh-token";
        RefreshTokenRequest request = new RefreshTokenRequest(rawToken);
        when(refreshTokenTransactionService.executeRefresh(rawToken))
                .thenReturn(RefreshTokenTransactionResult.reuseDetected());

        InvalidRefreshTokenException exception = assertThrows(InvalidRefreshTokenException.class,
                () -> authService.refresh(request));

        assertEquals("Refresh token has been reused", exception.getMessage());
        verifyRefreshInteractions(rawToken);
    }

    @Test
    void refreshWhenTransactionFails() {
        String rawToken = "invalid-refresh-token";
        RefreshTokenRequest request = new RefreshTokenRequest(rawToken);
        InvalidRefreshTokenException failure = new InvalidRefreshTokenException("Refresh token not found");
        when(refreshTokenTransactionService.executeRefresh(rawToken)).thenThrow(failure);

        InvalidRefreshTokenException exception = assertThrows(InvalidRefreshTokenException.class,
                () -> authService.refresh(request));

        assertSame(failure, exception);
        verifyRefreshInteractions(rawToken);
    }
    @Test
    void logoutSuccessfully() {
        String rawToken = "refresh-token";
        LogoutRequest request = new LogoutRequest(rawToken);

        assertDoesNotThrow(() -> authService.logout(request));

        verify(refreshTokenService).revokeTokenFamilyByRawToken(rawToken);
        verifyNoMoreInteractions(refreshTokenService);
        verifyNoInteractions(userRepository, passwordEncoder, jwtService, jwtProperties, refreshTokenTransactionService);
    }

    @Test
    void logoutFailsWhenRevocationFails() {
        String rawToken = "refresh-token";
        LogoutRequest request = new LogoutRequest(rawToken);
        RuntimeException revocationFailure = new RuntimeException("Failed to revoke refresh token family");
        doThrow(revocationFailure).when(refreshTokenService).revokeTokenFamilyByRawToken(rawToken);

        RuntimeException exception = assertThrows(RuntimeException.class, () -> authService.logout(request));

        assertSame(revocationFailure, exception);
        verify(refreshTokenService).revokeTokenFamilyByRawToken(rawToken);
        verifyNoMoreInteractions(refreshTokenService);
        verifyNoInteractions(userRepository, passwordEncoder, jwtService, jwtProperties, refreshTokenTransactionService);
    }

    private void verifyRefreshInteractions(String rawToken) {
        verify(refreshTokenTransactionService).executeRefresh(rawToken);
        verifyNoMoreInteractions(refreshTokenTransactionService);
        verifyNoInteractions(userRepository, passwordEncoder, jwtService, jwtProperties, refreshTokenService);
    }

    private User stubValidCredentials() {
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(PASSWORD_HASH);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(true);
        return user;
    }

}
