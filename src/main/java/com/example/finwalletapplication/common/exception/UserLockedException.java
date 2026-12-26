package com.example.finwalletapplication.common.exception;

public class UserLockedException extends RuntimeException{
    public UserLockedException(String message) {
        super(message);
    }
}
