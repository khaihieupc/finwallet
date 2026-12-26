package com.example.finwalletapplication.user.dto;

import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.enums.UserStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

@Getter
@AllArgsConstructor
public class CurrentUserResponse {
    private final UUID id;
    private final String email;
    private final String phoneNumber;
    private final UserRole role;
    private final UserStatus status;
    private final Instant createdAt;
}
