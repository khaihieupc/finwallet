package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.user.entity.User;

import java.util.Objects;

public record RefreshTokenRotationResult(
        RefreshTokenRotationStatus status,
        User user,
        String refreshToken
) {
    public RefreshTokenRotationResult {
        Objects.requireNonNull(status, "status must not be null");

        switch (status) {
            case SUCCESS -> {
                Objects.requireNonNull(user, "user must not be null for SUCCESS");
                if (refreshToken == null || refreshToken.isBlank()) {
                    throw new IllegalArgumentException("refreshToken must not be null or blank for SUCCESS");
                }
            }
            case REUSE_DETECTED -> {
                if (user != null || refreshToken != null) {
                    throw new IllegalArgumentException("user and refreshToken must both be null for REUSE_DETECTED");
                }
            }
        }
    }

    public static RefreshTokenRotationResult success(
            User user, String refreshToken) {
        return new RefreshTokenRotationResult(RefreshTokenRotationStatus.SUCCESS, user, refreshToken);
    }

    public static RefreshTokenRotationResult reuseDetected() {
        return new RefreshTokenRotationResult(RefreshTokenRotationStatus.REUSE_DETECTED, null, null);
    }

    @Override
    public String toString() {
        return "RefreshTokenRotationResult[status=" + status + "]";
    }
}
