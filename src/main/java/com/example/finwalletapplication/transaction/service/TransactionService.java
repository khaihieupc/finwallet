package com.example.finwalletapplication.transaction.service;

import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import com.example.finwalletapplication.transaction.repository.TransactionRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.service.WalletService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class TransactionService {
    private final WalletService walletService;
    private final TransactionRepository transactionRepository;

    public TransactionService(WalletService walletService, TransactionRepository transactionRepository) {
        this.walletService = walletService;
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public Transaction deposit(
            UUID userId,
            BigDecimal amount,
            String idempotencyKey
    ) {
        Wallet wallet = walletService.getCurrentWallet(userId);
        BigDecimal balanceBefore = wallet.getBalance();
        wallet.credit(amount);
        BigDecimal balanceAfter = wallet.getBalance();
        return transactionRepository.saveAndFlush(new Transaction(wallet, TransactionType.DEPOSIT, amount, balanceBefore, balanceAfter, idempotencyKey));
    }
    @Transactional
    public Transaction withdraw(
            UUID userId,
            BigDecimal amount,
            String idempotencyKey
    ) {
        Wallet wallet = walletService.getCurrentWallet(userId);
        BigDecimal balanceBefore = wallet.getBalance();
        wallet.debit(amount);
        BigDecimal balanceAfter = wallet.getBalance();
        return transactionRepository.saveAndFlush(new Transaction(wallet, TransactionType.WITHDRAW, amount, balanceBefore, balanceAfter, idempotencyKey));
    }
}
