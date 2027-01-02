package com.example.finwalletapplication.transaction.service;

import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class TransactionService {

    private final TransactionExecutionService transactionExecutionService;

    public TransactionService(TransactionExecutionService transactionExecutionService) {
        this.transactionExecutionService = transactionExecutionService;
    }


    public Transaction deposit(
            UUID userId,
            BigDecimal amount,
            String idempotencyKey
    ) {
        return processTransaction(userId, TransactionType.DEPOSIT, amount, idempotencyKey);
    }


    public Transaction withdraw(
            UUID userId,
            BigDecimal amount,
            String idempotencyKey
    ) {
        return processTransaction(userId, TransactionType.WITHDRAW, amount, idempotencyKey);
    }

    private Transaction processTransaction(
            UUID userId,
            TransactionType type,
            BigDecimal amount,
            String idempotencyKey
    ) {
        boolean existingTransaction =
                TransactionSynchronizationManager.isActualTransactionActive();
        try {
            return transactionExecutionService.execute(userId, type, amount, idempotencyKey);
        } catch (RuntimeException failure) {
            if (existingTransaction) {
                throw failure;
            }
            boolean recoverable =
                    failure instanceof OptimisticLockingFailureException
                            || (failure instanceof DataIntegrityViolationException
                            && isIdempotencyConstraintViolation(failure));

            if (!recoverable) {
                throw failure;
            }
            return transactionExecutionService.findExistingTransaction(userId, type, amount, idempotencyKey)
                    .orElseThrow(() -> failure);
        }
    }

    private boolean isIdempotencyConstraintViolation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ConstraintViolationException violation) {
                String sqlState = violation.getSQLState();
                String constraintName = violation.getConstraintName();
                if ("23505".equals(sqlState)
                        && "uk_transactions_wallet_idempotency_key".equals(constraintName)) {
                    return true;
                }
            }

            current = current.getCause();
        }
        return false;
    }
}
