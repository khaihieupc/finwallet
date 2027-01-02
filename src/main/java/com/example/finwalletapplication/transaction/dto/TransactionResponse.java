package com.example.finwalletapplication.transaction.dto;

import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@AllArgsConstructor
public class TransactionResponse {
    private final UUID id;
    private final TransactionType type;
    private final BigDecimal amount;
    private final String currency;
    private final BigDecimal balanceBefore;
    private final BigDecimal balanceAfter;
    private final Instant createdAt;

    public static TransactionResponse from(Transaction transaction) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getType(),
                transaction.getAmount(),
                transaction.getCurrency(),
                transaction.getBalanceBefore(),
                transaction.getBalanceAfter(),
                transaction.getCreatedAt()
        );
    }
}
