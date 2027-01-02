package com.example.finwalletapplication.transaction.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Getter;


import java.math.BigDecimal;

public record TransactionRequest(@NotNull @Positive BigDecimal amount) {
}
