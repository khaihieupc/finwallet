package com.example.finwalletapplication.transaction.controller;

import com.example.finwalletapplication.common.response.ApiResponse;
import com.example.finwalletapplication.transaction.dto.TransactionRequest;
import com.example.finwalletapplication.transaction.dto.TransactionResponse;
import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.service.TransactionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {
    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping("/deposit")
    public ApiResponse<TransactionResponse> deposit(
            @AuthenticationPrincipal UUID userId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransactionRequest request
    ) {
        Transaction transaction = transactionService.deposit(userId, request.amount(), idempotencyKey);
        return new ApiResponse<>(HttpStatus.OK.value(), "Nạp tiền thành công", TransactionResponse.from(transaction));
    }

    @PostMapping("/withdraw")
    public ApiResponse<TransactionResponse> withdraw(
            @AuthenticationPrincipal UUID userId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransactionRequest request
    ) {
        Transaction transaction = transactionService.withdraw(userId, request.amount(), idempotencyKey);
        return new ApiResponse<>(HttpStatus.OK.value(), "Rút tiền thành công", TransactionResponse.from(transaction));
    }
}
