package com.example.finwalletapplication.wallet.dto;

import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@AllArgsConstructor
public class WalletResponse {
    private final UUID id;
    private final BigDecimal balance;
    private final String currency;
    private final WalletStatus status;
    private final Instant createdAt;
    private final Instant updatedAt;

    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(wallet.getId(), wallet.getBalance(), wallet.getCurrency(), wallet.getStatus(), wallet.getCreatedAt(), wallet.getUpdatedAt());
    }
}
