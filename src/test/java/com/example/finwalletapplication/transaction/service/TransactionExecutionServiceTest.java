package com.example.finwalletapplication.transaction.service;

import com.example.finwalletapplication.common.exception.BalanceLimitExceededException;
import com.example.finwalletapplication.common.exception.IdempotencyConflictException;
import com.example.finwalletapplication.common.exception.InsufficientBalanceException;
import com.example.finwalletapplication.common.exception.UserNotAuthenticatedException;
import com.example.finwalletapplication.common.exception.WalletLockedException;
import com.example.finwalletapplication.common.exception.WalletNotFoundException;
import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import com.example.finwalletapplication.transaction.repository.TransactionRepository;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionExecutionServiceTest {
    private static final BigDecimal AMOUNT = new BigDecimal("50.00");
    private static final BigDecimal INITIAL_BALANCE = new BigDecimal("100.00");
    private static final String IDEMPOTENCY_KEY = "deposit-test";

    @Mock
    private WalletService walletService;

    @Mock
    private TransactionRepository transactionRepository;

    @InjectMocks
    private TransactionExecutionService executionService;

    private final UUID userId = UUID.randomUUID();
    private final Wallet wallet = new Wallet(new User("owner@example.com", "0912345678"));

    @Test
    void shouldDepositSuccessfully() {
        wallet.credit(INITIAL_BALANCE);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);
        when(transactionRepository.saveAndFlush(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Transaction result = executionService.execute(userId, TransactionType.DEPOSIT, AMOUNT, IDEMPOTENCY_KEY);

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).saveAndFlush(captor.capture());

        Transaction saved = captor.getValue();
        BigDecimal expectedBalance = new BigDecimal("150.00");
        assertSame(saved, result);
        assertSame(wallet, saved.getWallet());
        assertEquals(TransactionType.DEPOSIT, saved.getType());
        assertEquals(AMOUNT, saved.getAmount());
        assertEquals(wallet.getCurrency(), saved.getCurrency());
        assertEquals(INITIAL_BALANCE, saved.getBalanceBefore());
        assertEquals(expectedBalance, saved.getBalanceAfter());
        assertEquals(IDEMPOTENCY_KEY, saved.getIdempotencyKey());
        assertEquals(expectedBalance, wallet.getBalance());
    }

    @Test
    void shouldRejectDepositWhenUserIsInvalid() {
        UserNotAuthenticatedException failure = new UserNotAuthenticatedException("User not authenticated");
        when(walletService.getCurrentWallet(userId)).thenThrow(failure);

        assertSame(failure, assertThrows(UserNotAuthenticatedException.class,
                () -> executionService.execute(userId, TransactionType.DEPOSIT, AMOUNT, IDEMPOTENCY_KEY)));
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldRejectDepositWhenWalletNotFound() {
        WalletNotFoundException failure = new WalletNotFoundException("Wallet not found");
        when(walletService.getCurrentWallet(userId)).thenThrow(failure);

        assertSame(failure, assertThrows(WalletNotFoundException.class,
                () -> executionService.execute(userId, TransactionType.DEPOSIT, AMOUNT, IDEMPOTENCY_KEY)));
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldRejectDepositWhenWalletLocked() {
        wallet.credit(INITIAL_BALANCE);
        wallet.lock();
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        assertThrows(WalletLockedException.class, () -> executionService.execute(userId, TransactionType.DEPOSIT, AMOUNT, IDEMPOTENCY_KEY));
        assertEquals(INITIAL_BALANCE, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "0.50", "100000000000000000"})
    void shouldRejectDepositWithInvalidAmount(BigDecimal amount) {
        wallet.credit(INITIAL_BALANCE);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        assertThrows(IllegalArgumentException.class, () -> executionService.execute(userId, TransactionType.DEPOSIT, amount, IDEMPOTENCY_KEY));
        assertEquals(INITIAL_BALANCE, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldRejectDepositWhenBalanceExceedsLimit() {
        BigDecimal maximumBalance = new BigDecimal("99999999999999999.00");
        wallet.credit(maximumBalance);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        assertThrows(BalanceLimitExceededException.class,
                () -> executionService.execute(userId, TransactionType.DEPOSIT, BigDecimal.ONE, IDEMPOTENCY_KEY));
        assertEquals(maximumBalance, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void shouldRejectDepositWithInvalidIdempotencyKey(String key) {
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        assertThrows(IllegalArgumentException.class, () -> executionService.execute(userId, TransactionType.DEPOSIT, AMOUNT, key));
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldPropagateRepositoryException() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("Could not save deposit");
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);
        when(transactionRepository.saveAndFlush(any(Transaction.class))).thenThrow(failure);

        assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                () -> executionService.execute(userId, TransactionType.DEPOSIT, AMOUNT, IDEMPOTENCY_KEY)));
        verify(transactionRepository).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldWithdrawSuccessfully() {
        wallet.credit(INITIAL_BALANCE);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);
        when(transactionRepository.saveAndFlush(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Transaction result = executionService.execute(userId, TransactionType.WITHDRAW, AMOUNT, IDEMPOTENCY_KEY);

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).saveAndFlush(captor.capture());

        Transaction saved = captor.getValue();
        BigDecimal expectedBalance = new BigDecimal("50.00");
        assertSame(saved, result);
        assertSame(wallet, saved.getWallet());
        assertEquals(TransactionType.WITHDRAW, saved.getType());
        assertEquals(AMOUNT, saved.getAmount());
        assertEquals(wallet.getCurrency(), saved.getCurrency());
        assertEquals(INITIAL_BALANCE, saved.getBalanceBefore());
        assertEquals(expectedBalance, saved.getBalanceAfter());
        assertEquals(IDEMPOTENCY_KEY, saved.getIdempotencyKey());
        assertEquals(expectedBalance, wallet.getBalance());
    }

    @Test
    void shouldRejectWithdrawWhenUserIsInvalid() {
        UserNotAuthenticatedException failure = new UserNotAuthenticatedException("User not authenticated");
        when(walletService.getCurrentWallet(userId)).thenThrow(failure);

        assertSame(failure, assertThrows(UserNotAuthenticatedException.class,
                () -> executionService.execute(userId, TransactionType.WITHDRAW, AMOUNT, IDEMPOTENCY_KEY)));
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldRejectWithdrawWhenWalletNotFound() {
        WalletNotFoundException failure = new WalletNotFoundException("Wallet not found");
        when(walletService.getCurrentWallet(userId)).thenThrow(failure);

        assertSame(failure, assertThrows(WalletNotFoundException.class,
                () -> executionService.execute(userId, TransactionType.WITHDRAW, AMOUNT, IDEMPOTENCY_KEY)));
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldRejectWithdrawWhenWalletLocked() {
        wallet.credit(INITIAL_BALANCE);
        wallet.lock();
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        assertThrows(WalletLockedException.class, () -> executionService.execute(userId, TransactionType.WITHDRAW, AMOUNT, IDEMPOTENCY_KEY));
        assertEquals(INITIAL_BALANCE, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "0.50", "100000000000000000"})
    void shouldRejectWithdrawWithInvalidAmount(BigDecimal amount) {
        wallet.credit(INITIAL_BALANCE);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        assertThrows(IllegalArgumentException.class, () -> executionService.execute(userId, TransactionType.WITHDRAW, amount, IDEMPOTENCY_KEY));
        assertEquals(INITIAL_BALANCE, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldRejectWithdrawWhenBalanceIsInsufficient() {
        BigDecimal originalBalance = new BigDecimal("100.00");
        wallet.credit(originalBalance);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        assertThrows(InsufficientBalanceException.class,
                () -> executionService.execute(userId, TransactionType.WITHDRAW, new BigDecimal("101.00"), IDEMPOTENCY_KEY));
        assertEquals(originalBalance, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void shouldRejectWithdrawWithInvalidIdempotencyKey(String key) {
        wallet.credit(INITIAL_BALANCE);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        assertThrows(IllegalArgumentException.class, () -> executionService.execute(userId, TransactionType.WITHDRAW, AMOUNT, key));
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldPropagateRepositoryExceptionWhenWithdrawing() {
        wallet.credit(INITIAL_BALANCE);
        DataIntegrityViolationException failure = new DataIntegrityViolationException("Could not save withdrawal");
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);
        when(transactionRepository.saveAndFlush(any(Transaction.class))).thenThrow(failure);

        assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                () -> executionService.execute(userId, TransactionType.WITHDRAW, AMOUNT, IDEMPOTENCY_KEY)));
        verify(transactionRepository).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldWithdrawEntireBalance() {
        wallet.credit(INITIAL_BALANCE);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);
        when(transactionRepository.saveAndFlush(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        executionService.execute(userId, TransactionType.WITHDRAW, INITIAL_BALANCE, IDEMPOTENCY_KEY);

        ArgumentCaptor<Transaction> captor = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository).saveAndFlush(captor.capture());
        assertEquals(new BigDecimal("0.00"), wallet.getBalance());
        assertEquals(INITIAL_BALANCE, captor.getValue().getAmount());
        assertEquals(new BigDecimal("0.00"), captor.getValue().getBalanceAfter());
        assertEquals(TransactionType.WITHDRAW, captor.getValue().getType());
    }

    @Test
    void shouldReturnExistingTransactionForSamePayload() {
        Transaction existing = existingDeposit();
        BigDecimal before = wallet.getBalance();

        Transaction replay = executionService.execute(userId, TransactionType.DEPOSIT, new BigDecimal("50"), IDEMPOTENCY_KEY);

        assertSame(existing, replay);
        assertEquals(before, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldRejectSameKeyWithDifferentAmount() {
        existingDeposit();
        BigDecimal before = wallet.getBalance();

        assertThrows(IdempotencyConflictException.class, () ->
                executionService.execute(userId, TransactionType.DEPOSIT, BigDecimal.ONE, IDEMPOTENCY_KEY));

        assertEquals(before, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldRejectSameKeyWithDifferentType() {
        existingDeposit();
        BigDecimal before = wallet.getBalance();

        assertThrows(IdempotencyConflictException.class, () ->
                executionService.execute(userId, TransactionType.WITHDRAW, AMOUNT, IDEMPOTENCY_KEY));

        assertEquals(before, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldReplayTransactionWhenWalletLocked() {
        Transaction existing = existingDeposit();
        wallet.lock();
        BigDecimal before = wallet.getBalance();

        Transaction replay = executionService.execute(userId, TransactionType.DEPOSIT, AMOUNT, IDEMPOTENCY_KEY);

        assertSame(existing, replay);
        assertEquals(before, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldReplayWithdrawWhenBalanceIsInsufficient() {
        wallet.credit(new BigDecimal("20.00"));
        BigDecimal before = wallet.getBalance();
        Transaction existing = new Transaction(wallet, TransactionType.WITHDRAW, AMOUNT,
                new BigDecimal("70.00"), before, IDEMPOTENCY_KEY);
        stubExisting(existing);

        Transaction replay = executionService.execute(userId, TransactionType.WITHDRAW, AMOUNT, IDEMPOTENCY_KEY);

        assertSame(existing, replay);
        assertEquals(before, wallet.getBalance());
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    @Test
    void shouldFindExistingTransaction() {
        Transaction existing = existingDeposit();
        BigDecimal before = wallet.getBalance();

        Transaction found = executionService.findExistingTransaction(userId, TransactionType.DEPOSIT, AMOUNT, IDEMPOTENCY_KEY)
                .orElseThrow();

        assertSame(existing, found);
        assertEquals(before, wallet.getBalance());
        verify(transactionRepository).findByWallet_IdAndIdempotencyKey(wallet.getId(), IDEMPOTENCY_KEY);
        verify(transactionRepository, never()).saveAndFlush(any(Transaction.class));
    }

    private Transaction existingDeposit() {
        wallet.credit(new BigDecimal("150.00"));
        Transaction existing = new Transaction(
                wallet, TransactionType.DEPOSIT, AMOUNT, INITIAL_BALANCE, wallet.getBalance(), IDEMPOTENCY_KEY);
        stubExisting(existing);
        return existing;
    }

    private void stubExisting(Transaction existing) {
        UUID walletId = UUID.randomUUID();
        ReflectionTestUtils.setField(wallet, "id", walletId);
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);
        when(transactionRepository.findByWallet_IdAndIdempotencyKey(walletId, IDEMPOTENCY_KEY))
                .thenReturn(Optional.of(existing));
    }
}
