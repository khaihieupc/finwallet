package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.auth.dto.LoginResponse;
import com.example.finwalletapplication.common.config.JwtProperties;
import com.example.finwalletapplication.common.sercurity.JwtService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefreshTokenTransactionService {
    private final RefreshTokenService refreshTokenService;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private static final String TOKEN_TYPE = "Bearer";


    public RefreshTokenTransactionService(RefreshTokenService refreshTokenService, JwtService jwtService, JwtProperties jwtProperties) {
        this.refreshTokenService = refreshTokenService;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
    }

    @Transactional
    public RefreshTokenTransactionResult executeRefresh(String rawToken) {
        RefreshTokenRotationResult refreshTokenRotationResult = refreshTokenService.rotateRefreshToken(rawToken);
        if (RefreshTokenRotationStatus.REUSE_DETECTED.equals(refreshTokenRotationResult.status())) {
            return RefreshTokenTransactionResult.reuseDetected();
        }
        String accessToken = jwtService.generateAccessToken(refreshTokenRotationResult.user());
        long expiresIn = jwtProperties.getAccessTokenExpiration() / 1000;
        long refreshTokenExpiresIn = jwtProperties.getRefreshTokenExpiration() / 1000;
        LoginResponse loginResponse = new LoginResponse(accessToken
                , refreshTokenRotationResult.refreshToken()
                , TOKEN_TYPE
                , expiresIn
                , refreshTokenExpiresIn);
        return RefreshTokenTransactionResult.success(loginResponse);
    }
}
