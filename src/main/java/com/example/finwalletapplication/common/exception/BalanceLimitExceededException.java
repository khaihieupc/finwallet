package com.example.finwalletapplication.common.exception;

public class BalanceLimitExceededException extends RuntimeException {
    public BalanceLimitExceededException(String message) {
        super(message);
    }
}
