package com.example.finwalletapplication.transaction;

import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.wallet.entity.Wallet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static com.example.finwalletapplication.transaction.enums.TransactionType.DEPOSIT;
import static com.example.finwalletapplication.transaction.enums.TransactionType.WITHDRAW;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TransactionTest {
    private static final BigDecimal AMOUNT = new BigDecimal("50");
    private static final BigDecimal BALANCE_BEFORE = new BigDecimal("100");
    private static final BigDecimal BALANCE_AFTER_DEPOSIT = new BigDecimal("150");
    private static final String IDEMPOTENCY_KEY = "transaction-test";

    private final Wallet wallet = new Wallet(new User("owner@example.com", "0912345678"));

    @Test
    void shouldCreateValidDeposit() {
        Transaction transaction = new Transaction(
                wallet, DEPOSIT, AMOUNT, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, IDEMPOTENCY_KEY);

        assertSame(wallet, transaction.getWallet());
        assertEquals(DEPOSIT, transaction.getType());
        assertEquals(new BigDecimal("50.00"), transaction.getAmount());
        assertEquals(new BigDecimal("100.00"), transaction.getBalanceBefore());
        assertEquals(new BigDecimal("150.00"), transaction.getBalanceAfter());
        assertEquals(IDEMPOTENCY_KEY, transaction.getIdempotencyKey());
    }

    @Test
    void shouldCreateValidWithdrawal() {
        Transaction transaction = new Transaction(
                wallet, WITHDRAW, AMOUNT, BALANCE_BEFORE, new BigDecimal("50"), IDEMPOTENCY_KEY);

        assertSame(wallet, transaction.getWallet());
        assertEquals(WITHDRAW, transaction.getType());
        assertEquals(new BigDecimal("50.00"), transaction.getAmount());
        assertEquals(new BigDecimal("100.00"), transaction.getBalanceBefore());
        assertEquals(new BigDecimal("50.00"), transaction.getBalanceAfter());
    }

    @Test
    void shouldRejectNullWallet() {
        assertThrows(NullPointerException.class, () ->
                new Transaction(null, DEPOSIT, AMOUNT, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, IDEMPOTENCY_KEY));
    }

    @Test
    void shouldRejectNullTransactionType() {
        assertThrows(NullPointerException.class, () ->
                new Transaction(wallet, null, AMOUNT, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, IDEMPOTENCY_KEY));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "0.50", "100000000000000000"})
    void shouldRejectInvalidAmount(BigDecimal amount) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () ->
                new Transaction(wallet, DEPOSIT, amount, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, IDEMPOTENCY_KEY));
        assertEquals("Amount is invalid", failure.getMessage());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"-1", "0.50", "100000000000000000"})
    void shouldRejectInvalidBalanceBefore(BigDecimal balanceBefore) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () ->
                new Transaction(wallet, DEPOSIT, AMOUNT, balanceBefore, BALANCE_AFTER_DEPOSIT, IDEMPOTENCY_KEY));
        assertEquals("Balance before is invalid", failure.getMessage());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"-1", "0.50", "100000000000000000"})
    void shouldRejectInvalidBalanceAfter(BigDecimal balanceAfter) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () ->
                new Transaction(wallet, DEPOSIT, AMOUNT, BALANCE_BEFORE, balanceAfter, IDEMPOTENCY_KEY));
        assertEquals("Balance after is invalid", failure.getMessage());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "\t"})
    void shouldRejectBlankOrNullIdempotencyKey(String key) {
        assertThrows(IllegalArgumentException.class, () ->
                new Transaction(wallet, DEPOSIT, AMOUNT, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, key));
    }

    @Test
    void shouldEnforceIdempotencyKeyLength() {
        String key = "a".repeat(100);
        Transaction transaction = new Transaction(wallet, DEPOSIT, AMOUNT, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, key);

        assertEquals(key, transaction.getIdempotencyKey());
        assertThrows(IllegalArgumentException.class, () ->
                new Transaction(wallet, DEPOSIT, AMOUNT, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, key + "a"));
    }

    @ParameterizedTest
    @CsvSource({"DEPOSIT, 149", "WITHDRAW, 51"})
    void shouldRejectIncorrectBalanceIntegrity(TransactionType type, BigDecimal balanceAfter) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () ->
                new Transaction(wallet, type, AMOUNT, BALANCE_BEFORE, balanceAfter, IDEMPOTENCY_KEY));
        assertEquals("Balance after does not match the transaction", failure.getMessage());
    }

    @Test
    void shouldUseWalletCurrency() {
        Transaction transaction = new Transaction(
                wallet, DEPOSIT, AMOUNT, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, IDEMPOTENCY_KEY);
        assertEquals("VND", transaction.getCurrency());

        ReflectionTestUtils.setField(wallet, "currency", "USD");
        Transaction otherCurrency = new Transaction(
                wallet, DEPOSIT, AMOUNT, BALANCE_BEFORE, BALANCE_AFTER_DEPOSIT, IDEMPOTENCY_KEY);
        assertEquals(wallet.getCurrency(), otherCurrency.getCurrency());
    }

    @ParameterizedTest
    @CsvSource({"DEPOSIT, 150", "WITHDRAW, 50"})
    void shouldNotChangeWalletBalance(TransactionType type, BigDecimal balanceAfter) {
        wallet.credit(BALANCE_BEFORE);
        BigDecimal originalBalance = wallet.getBalance();

        new Transaction(wallet, type, AMOUNT, originalBalance, balanceAfter, IDEMPOTENCY_KEY);

        assertEquals(originalBalance, wallet.getBalance());
    }
}
