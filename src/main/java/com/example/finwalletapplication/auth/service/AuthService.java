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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenTransactionService refreshTokenTransactionService;
    private static final String TOKEN_TYPE = "Bearer";

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService, JwtProperties jwtProperties, RefreshTokenService refreshTokenService, RefreshTokenTransactionService refreshTokenTransactionService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
        this.refreshTokenService = refreshTokenService;
        this.refreshTokenTransactionService = refreshTokenTransactionService;
    }


    public LoginResponse login(LoginRequest loginRequest) {
        String loginFailMessage = "Email hoặc mật khẩu không chính xác.";
        User user = userRepository.findByEmail(loginRequest.getEmail())
                .orElseThrow(() -> new InvalidCredentialsException(loginFailMessage));
        if (user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
            throw new InvalidCredentialsException(loginFailMessage);
        }
        if (!passwordEncoder.matches(loginRequest.getPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException(loginFailMessage);
        }
        if (!UserStatus.ACTIVE.equals(user.getStatus())) {
            throw new InvalidCredentialsException("User is not active");
        }
        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.createRefreshToken(user);
        return new LoginResponse(accessToken
                , refreshToken
                , TOKEN_TYPE
                , jwtProperties.getAccessTokenExpiration() / 1000
                , jwtProperties.getRefreshTokenExpiration() / 1000);

    }

    public LoginResponse refresh(RefreshTokenRequest request) {
        RefreshTokenTransactionResult refreshTokenTransactionResult = refreshTokenTransactionService.executeRefresh(request.getRefreshToken());
        if (RefreshTokenRotationStatus.REUSE_DETECTED.equals(refreshTokenTransactionResult.status())) {
            throw new InvalidRefreshTokenException("Refresh token has been reused");
        }
        return refreshTokenTransactionResult.response();
    }

    public void logout(LogoutRequest request) {
        refreshTokenService.revokeTokenFamilyByRawToken(request.getRefreshToken());
    }
}
