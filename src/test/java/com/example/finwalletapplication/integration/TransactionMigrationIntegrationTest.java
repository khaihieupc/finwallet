package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class TransactionMigrationIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    private UUID createWallet() {
        String email = "wallet-" + UUID.randomUUID() + "@example.com";
        String phoneNumber = "0" + ThreadLocalRandom.current().nextInt(300_000_000, 1_000_000_000);
        User owner = userRepository.saveAndFlush(new User(email, phoneNumber));
        return walletRepository.saveAndFlush(new Wallet(owner)).getId();
    }

    private int insertTransaction(
            UUID walletId,
            String type,
            BigDecimal amount,
            String currency,
            BigDecimal balanceBefore,
            BigDecimal balanceAfter,
            String idempotencyKey
    ) {
        return jdbcTemplate.update("""
                INSERT INTO public.transactions (
                    wallet_id, type, amount, currency, balance_before, balance_after, idempotency_key
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, walletId, type, amount, currency, balanceBefore, balanceAfter, idempotencyKey);
    }

    @Test
    void shouldInsertValidDepositTransaction() {
        UUID walletId = createWallet();
        BigDecimal amount = new BigDecimal("100000.00");
        BigDecimal balanceBefore = new BigDecimal("0.00");
        BigDecimal balanceAfter = new BigDecimal("100000.00");
        String idempotencyKey = "isolation-deposit";

        int insertCount = insertTransaction(
                walletId, "DEPOSIT", amount, "VND", balanceBefore, balanceAfter, idempotencyKey);

        assertEquals(1, insertCount);

        Map<String, Object> stored = jdbcTemplate.queryForMap("""
                SELECT id, wallet_id, type, amount, currency, balance_before, balance_after,
                       idempotency_key, created_at
                FROM public.transactions
                WHERE wallet_id = ? AND idempotency_key = ?
                """, walletId, idempotencyKey);

        assertNotNull(stored.get("id"));
        assertEquals(walletId, stored.get("wallet_id"));
        assertEquals("DEPOSIT", stored.get("type"));
        assertEquals(amount, stored.get("amount"));
        assertEquals("VND", stored.get("currency"));
        assertEquals(balanceBefore, stored.get("balance_before"));
        assertEquals(balanceAfter, stored.get("balance_after"));
        assertEquals(idempotencyKey, stored.get("idempotency_key"));
        assertNotNull(stored.get("created_at"));
    }

    @Test
    void shouldInsertValidWithdrawTransaction() {
        UUID walletId = createWallet();
        BigDecimal amount = new BigDecimal("50000.00");
        BigDecimal balanceBefore = new BigDecimal("100000.00");
        BigDecimal balanceAfter = new BigDecimal("50000.00");
        String idempotencyKey = "isolation-withdraw";

        int insertCount = insertTransaction(
                walletId, "WITHDRAW", amount, "VND", balanceBefore, balanceAfter, idempotencyKey);

        assertEquals(1, insertCount);

        Map<String, Object> stored = jdbcTemplate.queryForMap("""
                SELECT id, wallet_id, type, amount, currency, balance_before, balance_after,
                       idempotency_key, created_at
                FROM public.transactions
                WHERE wallet_id = ? AND idempotency_key = ?
                """, walletId, idempotencyKey);

        assertNotNull(stored.get("id"));
        assertEquals(walletId, stored.get("wallet_id"));
        assertEquals("WITHDRAW", stored.get("type"));
        assertEquals(amount, stored.get("amount"));
        assertEquals("VND", stored.get("currency"));
        assertEquals(balanceBefore, stored.get("balance_before"));
        assertEquals(balanceAfter, stored.get("balance_after"));
        assertEquals(idempotencyKey, stored.get("idempotency_key"));
        assertNotNull(stored.get("created_at"));
    }

    @Test
    void shouldAllowMultipleTransactionsForSameWallet() {
        UUID walletId = createWallet();
        BigDecimal depositAmount = new BigDecimal("100000.00");
        BigDecimal withdrawalAmount = new BigDecimal("40000.00");
        BigDecimal balanceAfterDeposit = depositAmount;
        BigDecimal balanceAfterWithdrawal = new BigDecimal("60000.00");

        int insertedDeposits = insertTransaction(walletId, "DEPOSIT", depositAmount, "VND",
                new BigDecimal("0.00"), balanceAfterDeposit, "same-wallet-deposit");
        int insertedWithdrawals = insertTransaction(walletId, "WITHDRAW", withdrawalAmount, "VND",
                balanceAfterDeposit, balanceAfterWithdrawal, "same-wallet-withdrawal");

        assertEquals(1, insertedDeposits);
        assertEquals(1, insertedWithdrawals);
        assertEquals(2L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.transactions WHERE wallet_id = ?", Long.class, walletId));
    }

    @Test
    void shouldAllowSameIdempotencyKeyForDifferentWallets() {
        UUID firstWalletId = createWallet();
        UUID secondWalletId = createWallet();
        String sharedIdempotencyKey = "shared-deposit";
        BigDecimal depositAmount = new BigDecimal("100000.00");
        BigDecimal initialBalance = new BigDecimal("0.00");

        int firstInsertCount = insertTransaction(firstWalletId, "DEPOSIT", depositAmount, "VND",
                initialBalance, depositAmount, sharedIdempotencyKey);
        int secondInsertCount = insertTransaction(secondWalletId, "DEPOSIT", depositAmount, "VND",
                initialBalance, depositAmount, sharedIdempotencyKey);

        assertEquals(1, firstInsertCount);
        assertEquals(1, secondInsertCount);
        assertEquals(2L, jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT wallet_id)
                FROM public.transactions
                WHERE idempotency_key = ? AND wallet_id IN (?, ?)
                """, Long.class, sharedIdempotencyKey, firstWalletId, secondWalletId));
    }
    @Test
    void shouldRejectDuplicateIdempotencyKey() {
        UUID walletId = createWallet();
        String idempotencyKey = UUID.randomUUID().toString();
        BigDecimal originalAmount = new BigDecimal("100000.00");
        BigDecimal duplicateAmount = new BigDecimal("40000.00");

        assertEquals(1, insertTransaction(walletId, "DEPOSIT", originalAmount, "VND",
                new BigDecimal("0.00"), originalAmount, idempotencyKey));

        assertConstraintViolation("23505",
                () -> insertTransaction(walletId, "DEPOSIT", duplicateAmount, "VND",
                        originalAmount, originalAmount.add(duplicateAmount), idempotencyKey));

        assertEquals(1L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.transactions WHERE wallet_id = ?", Long.class, walletId));
        assertEquals(originalAmount, jdbcTemplate.queryForObject("""
                SELECT amount
                FROM public.transactions
                WHERE wallet_id = ? AND idempotency_key = ?
                """, BigDecimal.class, walletId, idempotencyKey));
    }

    @Test
    void shouldRejectNonExistentWallet() {
        UUID walletId = UUID.randomUUID();

        assertRejectedTransaction(walletId, "23503", "DEPOSIT", new BigDecimal("100.00"), "VND",
                new BigDecimal("0.00"), new BigDecimal("100.00"), "constraint-test");
    }

    @Test
    void shouldRejectInvalidTransactionType() {
        UUID walletId = createWallet();

        assertRejectedTransaction(walletId, "23514", "TRANSFER", new BigDecimal("100.00"), "VND",
                new BigDecimal("0.00"), new BigDecimal("100.00"), "constraint-test");
    }

    @Test
    void shouldRejectInvalidCurrency() {
        UUID walletId = createWallet();

        PSQLException failure = assertRejectedTransaction(walletId, "23514", "DEPOSIT", new BigDecimal("100.00"), "USD",
                new BigDecimal("0.00"), new BigDecimal("100.00"), "constraint-test");
        assertConstraintName("chk_transactions_currency", failure);
    }

    @ParameterizedTest
    @CsvSource({
            "0.00, 100.00, 100.00, chk_transactions_amount",
            "-10.00, 100.00, 90.00, chk_transactions_amount",
            "0.50, 100.00, 100.50,",
            "NaN, 0, NaN,"
    })
    void shouldRejectInvalidAmount(String amount, String balanceBefore, String balanceAfter, String constraintName) {
        assertRejectedNumericTransaction("DEPOSIT", amount, balanceBefore, balanceAfter, constraintName);
    }

    @ParameterizedTest
    @CsvSource({"-10.00, 90.00, chk_transactions_balance_before", "0.50, 100.50,", "NaN, 100,", "NaN, NaN,"})
    void shouldRejectInvalidBalanceBefore(String balanceBefore, String balanceAfter, String constraintName) {
        assertRejectedNumericTransaction("DEPOSIT", "100.00", balanceBefore, balanceAfter, constraintName);
    }

    @ParameterizedTest
    @CsvSource({
            "WITHDRAW, 90.00, -10.00, chk_transactions_balance_after",
            "WITHDRAW, 100.50, 0.50,",
            "DEPOSIT, 0, NaN,"
    })
    void shouldRejectInvalidBalanceAfter(String type, String balanceBefore, String balanceAfter, String constraintName) {
        assertRejectedNumericTransaction(type, "100.00", balanceBefore, balanceAfter, constraintName);
    }

    @ParameterizedTest
    @CsvSource({"DEPOSIT, 90.00", "WITHDRAW, 60.00"})
    void shouldRejectInvalidBalanceIntegrity(String type, BigDecimal balanceAfter) {
        UUID walletId = createWallet();

        PSQLException failure = assertRejectedTransaction(walletId, "23514", type, new BigDecimal("50.00"), "VND",
                new BigDecimal("100.00"), balanceAfter, "constraint-test");
        assertConstraintName("chk_transactions_balance_integrity", failure);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void shouldRejectInvalidIdempotencyKey(String idempotencyKey) {
        UUID walletId = createWallet();
        BigDecimal amount = new BigDecimal("100.00");
        String expectedSqlState = idempotencyKey == null ? "23502" : "23514";

        PSQLException failure = assertRejectedTransaction(walletId, expectedSqlState, "DEPOSIT", amount, "VND",
                BigDecimal.ZERO, amount, idempotencyKey);
        if (idempotencyKey != null) {
            assertConstraintName("chk_transactions_idempotency_key", failure);
        }
    }

    private void assertRejectedNumericTransaction(String type, String amount, String balanceBefore,
                                                   String balanceAfter, String constraintName) {
        UUID walletId = createWallet();

        PSQLException failure = assertConstraintViolation("23514", () -> jdbcTemplate.update("""
                INSERT INTO public.transactions (
                    wallet_id, type, amount, currency, balance_before, balance_after, idempotency_key
                )
                VALUES (?, ?, CAST(? AS numeric), 'VND', CAST(? AS numeric), CAST(? AS numeric), ?)
                """, walletId, type, amount, balanceBefore, balanceAfter, "constraint-test"));
        if (constraintName != null) {
            assertConstraintName(constraintName, failure);
        }

        assertEquals(0L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.transactions WHERE wallet_id = ?", Long.class, walletId));
    }

    @Test
    void shouldPreventWalletDeletionWhenTransactionsExist() {
        UUID walletId = createWallet();
        BigDecimal amount = new BigDecimal("100.00");
        assertEquals(1, insertTransaction(walletId, "DEPOSIT", amount, "VND",
                BigDecimal.ZERO, amount, "prevent-wallet-deletion"));

        assertConstraintViolation("23503", () ->
                jdbcTemplate.update("DELETE FROM public.wallets WHERE id = ?", walletId));

        assertEquals(1L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.wallets WHERE id = ?", Long.class, walletId));
        assertEquals(1L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.transactions WHERE wallet_id = ?", Long.class, walletId));
    }

    private PSQLException assertRejectedTransaction(UUID walletId, String sqlState, String type, BigDecimal amount,
                                           String currency, BigDecimal balanceBefore, BigDecimal balanceAfter,
                                           String idempotencyKey) {
        PSQLException failure = assertConstraintViolation(sqlState, () ->
                insertTransaction(walletId, type, amount, currency, balanceBefore, balanceAfter, idempotencyKey));
        assertEquals(0L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.transactions WHERE wallet_id = ?", Long.class, walletId));
        return failure;
    }

    private PSQLException assertConstraintViolation(String sqlState, Runnable operation) {
        DataIntegrityViolationException failure = assertThrows(DataIntegrityViolationException.class, operation::run);
        PSQLException cause = assertInstanceOf(PSQLException.class, failure.getMostSpecificCause());
        assertEquals(sqlState, cause.getSQLState());
        return cause;
    }

    private void assertConstraintName(String expectedName, PSQLException failure) {
        var serverError = failure.getServerErrorMessage();
        assertNotNull(serverError);
        assertEquals(expectedName, serverError.getConstraint());
    }
}
