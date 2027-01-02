package com.example.finwalletapplication.transaction.service;

import com.example.finwalletapplication.common.exception.IdempotencyConflictException;
import com.example.finwalletapplication.common.money.VndMoney;
import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import com.example.finwalletapplication.transaction.repository.TransactionRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.service.WalletService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransactionExecutionService {
    private final WalletService walletService;
    private final TransactionRepository transactionRepository;

    public TransactionExecutionService(WalletService walletService, TransactionRepository transactionRepository) {
        this.walletService = walletService;
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public Transaction execute(
            UUID userId,
            TransactionType type,
            BigDecimal amount,
            String idempotencyKey
    ) {
        Wallet wallet = walletService.getCurrentWallet(userId);
        BigDecimal normalizedAmount = VndMoney.validateAndNormalize(amount, false, "Số tiền không hợp lệ");
        validateIdempotencyKey(idempotencyKey);
        Optional<Transaction> existing = findMatchingTransaction(wallet.getId(), type, normalizedAmount, idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        BigDecimal balanceBefore = wallet.getBalance();
        switch (type) {
            case DEPOSIT -> wallet.credit(normalizedAmount);
            case WITHDRAW -> wallet.debit(normalizedAmount);
        }

        Transaction transaction = new Transaction(
                wallet, type, normalizedAmount, balanceBefore, wallet.getBalance(), idempotencyKey);
        return transactionRepository.saveAndFlush(transaction);
    }

    @Transactional(readOnly = true)
    public Optional<Transaction> findExistingTransaction(
            UUID userId,
            TransactionType type,
            BigDecimal amount,
            String idempotencyKey
    ) {
        Wallet wallet = walletService.getCurrentWallet(userId);
        BigDecimal normalizedAmount = VndMoney.validateAndNormalize(amount, false, "Số tiền không hợp lệ");
        validateIdempotencyKey(idempotencyKey);
        return findMatchingTransaction(wallet.getId(), type, normalizedAmount, idempotencyKey);
    }

    private Optional<Transaction> findMatchingTransaction(
            UUID walletId,
            TransactionType type,
            BigDecimal amount,
            String idempotencyKey
    ) {
        return transactionRepository.findByWallet_IdAndIdempotencyKey(walletId, idempotencyKey)
                .map(transaction -> {
                    if (transaction.getType() != type || amount.compareTo(transaction.getAmount()) != 0) {
                        throw new IdempotencyConflictException("Payload not match");
                    }
                    return transaction;
                });
    }

    private void validateIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()
                || idempotencyKey.codePointCount(0, idempotencyKey.length()) > 100) {
            throw new IllegalArgumentException("Idempotency key must be non-blank and at most 100 characters");
        }
    }


}
