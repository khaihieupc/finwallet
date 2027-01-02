package com.example.finwalletapplication.transaction.service;

import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.wallet.entity.Wallet;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import static com.example.finwalletapplication.transaction.enums.TransactionType.DEPOSIT;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionServiceTest {
    private static final String IDEMPOTENCY_CONSTRAINT = "uk_transactions_wallet_idempotency_key";
    private static final String KEY = "request-key";
    private static final BigDecimal AMOUNT = new BigDecimal("50.00");

    @Mock
    private TransactionExecutionService executionService;

    @InjectMocks
    private TransactionService service;

    private final UUID userId = UUID.randomUUID();

    @ParameterizedTest
    @EnumSource(TransactionType.class)
    void shouldReturnExecutionResult(TransactionType type) {
        Wallet wallet = new Wallet(new User("owner@example.com", "0912345678"));
        BigDecimal before = new BigDecimal("100.00");
        BigDecimal after = type == DEPOSIT ? before.add(AMOUNT) : before.subtract(AMOUNT);
        Transaction expected = new Transaction(wallet, type, AMOUNT, before, after, KEY);
        when(executionService.execute(userId, type, AMOUNT, KEY)).thenReturn(expected);

        Transaction actual = type == DEPOSIT ? service.deposit(userId, AMOUNT, KEY) : service.withdraw(userId, AMOUNT, KEY);

        assertSame(expected, actual);
        verify(executionService, never()).findExistingTransaction(userId, type, AMOUNT, KEY);
    }

    @Test
    void shouldRecoverFromMatchingUniqueConstraintViolation() {
        Transaction existing = existingDeposit();
        when(executionService.execute(userId, DEPOSIT, AMOUNT, KEY))
                .thenThrow(constraintFailure("23505", IDEMPOTENCY_CONSTRAINT));
        when(executionService.findExistingTransaction(userId, DEPOSIT, AMOUNT, KEY)).thenReturn(Optional.of(existing));

        assertSame(existing, service.deposit(userId, AMOUNT, KEY));
    }

    @ParameterizedTest
    @CsvSource({"23505, other_unique_constraint", "23514, uk_transactions_wallet_idempotency_key"})
    void shouldRethrowUnrelatedConstraintViolation(String sqlState, String constraintName) {
        assertRethrownWithoutRecovery(constraintFailure(sqlState, constraintName));
    }

    @Test
    void shouldRecoverFromOptimisticLockingConflict() {
        Transaction existing = existingDeposit();
        when(executionService.execute(userId, DEPOSIT, AMOUNT, KEY))
                .thenThrow(new OptimisticLockingFailureException("Stale wallet"));
        when(executionService.findExistingTransaction(userId, DEPOSIT, AMOUNT, KEY)).thenReturn(Optional.of(existing));

        assertSame(existing, service.deposit(userId, AMOUNT, KEY));
    }

    @Test
    void shouldRethrowOriginalExceptionWhenRecoveryFindsNoTransaction() {
        var failure = new OptimisticLockingFailureException("Stale wallet");
        when(executionService.execute(userId, DEPOSIT, AMOUNT, KEY)).thenThrow(failure);
        when(executionService.findExistingTransaction(userId, DEPOSIT, AMOUNT, KEY)).thenReturn(Optional.empty());

        assertSame(failure, assertThrows(OptimisticLockingFailureException.class,
                () -> service.deposit(userId, AMOUNT, KEY)));
        verify(executionService).findExistingTransaction(userId, DEPOSIT, AMOUNT, KEY);
    }

    @Test
    void shouldRethrowUnsupportedExceptionWithoutRecovery() {
        assertRethrownWithoutRecovery(new IllegalArgumentException("Invalid amount"));
    }

    @Test
    void shouldNotRecoverInsideAnOuterTransaction() {
        boolean previouslyActive = TransactionSynchronizationManager.isActualTransactionActive();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertRethrownWithoutRecovery(new OptimisticLockingFailureException("Stale wallet"));
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(previouslyActive);
        }
    }

    private void assertRethrownWithoutRecovery(RuntimeException failure) {
        when(executionService.execute(userId, DEPOSIT, AMOUNT, KEY)).thenThrow(failure);

        assertSame(failure, assertThrows(failure.getClass(), () -> service.deposit(userId, AMOUNT, KEY)));
        verify(executionService, never()).findExistingTransaction(userId, DEPOSIT, AMOUNT, KEY);
    }

    private Transaction existingDeposit() {
        Wallet wallet = new Wallet(new User("owner@example.com", "0912345678"));
        return new Transaction(wallet, DEPOSIT, AMOUNT, BigDecimal.ZERO, AMOUNT, KEY);
    }

    private DataIntegrityViolationException constraintFailure(String sqlState, String constraintName) {
        SQLException cause = new SQLException("Constraint violation", sqlState);
        var violation = new ConstraintViolationException("Constraint violation", cause, constraintName);
        return new DataIntegrityViolationException("Could not save transaction", violation);
    }
}
