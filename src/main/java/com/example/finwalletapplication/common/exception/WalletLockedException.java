package com.example.finwalletapplication.common.exception;

public class WalletLockedException extends RuntimeException {
    public WalletLockedException(String message) {
        super(message);
    }
}
