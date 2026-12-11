package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.auth.dto.LoginRequest;
import com.example.finwalletapplication.auth.dto.LoginResponse;
import com.example.finwalletapplication.common.config.JwtProperties;
import com.example.finwalletapplication.common.exception.InvalidCredentialsException;
import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
    @InjectMocks
    private AuthService authService;

    @Test
    void loginSuccessfully() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(PASSWORD_HASH);
        String accessToken = "access-token";
        long expirationMillis = 900_000L;

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn(accessToken);
        when(jwtProperties.getAccessTokenExpiration()).thenReturn(expirationMillis);

        LoginResponse response = authService.login(loginRequest);

        assertNotNull(response);
        assertEquals(accessToken, response.getAccessToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(900L, response.getExpiresIn());
        verify(userRepository).findByEmail(EMAIL);
        verify(passwordEncoder).matches(PASSWORD, PASSWORD_HASH);
        verify(jwtService).generateAccessToken(user);
        verify(jwtProperties).getAccessTokenExpiration();
    }

    @Test
    void loginFailsWhenEmailNotFound() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        when(userRepository.findByEmail(EMAIL))
                .thenReturn(Optional.empty());
        assertThrows(InvalidCredentialsException.class, () -> authService.login(loginRequest));
        InvalidCredentialsException exception = assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(loginRequest)
        );

        assertEquals(
                "Email hoặc mật khẩu không chính xác.",
                exception.getMessage()
        );
        verifyNoInteractions(passwordEncoder, jwtService, jwtProperties);
    }

    @Test
    void loginFailsWhenPasswordIncorrect() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(PASSWORD_HASH);

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(false);
        assertThrows(InvalidCredentialsException.class, () -> authService.login(loginRequest));
        InvalidCredentialsException exception = assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(loginRequest)
        );

        assertEquals(
                "Email hoặc mật khẩu không chính xác.",
                exception.getMessage()
        );
        verifyNoInteractions(jwtService, jwtProperties);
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
        verifyNoInteractions(jwtService, jwtProperties);
    }

    @Test
    void loginFailsWhenPasswordHashIsNull() {
        LoginRequest loginRequest = new LoginRequest(EMAIL, PASSWORD);
        User user = new User(EMAIL, "0123456789");
        user.setPasswordHash(null);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        assertThrows(
                InvalidCredentialsException.class, () -> authService.login(loginRequest));
        verifyNoInteractions(passwordEncoder, jwtService, jwtProperties);
    }
}
