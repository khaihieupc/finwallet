package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.auth.dto.LoginResponse;

import java.util.Objects;

public record RefreshTokenTransactionResult(RefreshTokenRotationStatus status,
                                            LoginResponse response) {
    public RefreshTokenTransactionResult {
        Objects.requireNonNull(status, "status must not be null");
        switch (status) {
            case SUCCESS -> Objects.requireNonNull(
                    response, "response must not be null for SUCCESS"
            );
            case REUSE_DETECTED -> {
                if (response != null) {
                    throw new IllegalArgumentException("response must be null for REUSE_DETECTED");
                }
            }
        }
    }

    public static RefreshTokenTransactionResult success(
            LoginResponse response) {
        return new RefreshTokenTransactionResult(RefreshTokenRotationStatus.SUCCESS, response);
    }

    public static RefreshTokenTransactionResult reuseDetected() {
        return new RefreshTokenTransactionResult(RefreshTokenRotationStatus.REUSE_DETECTED, null);
    }

    @Override
    public String toString() {
        return "RefreshTokenTransactionResult[status=" + status + "]";
    }
}
