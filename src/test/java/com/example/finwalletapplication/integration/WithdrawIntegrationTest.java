package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.common.exception.InsufficientBalanceException;
import com.example.finwalletapplication.common.exception.UserLockedException;
import com.example.finwalletapplication.common.exception.WalletLockedException;
import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import com.example.finwalletapplication.transaction.repository.TransactionRepository;
import com.example.finwalletapplication.transaction.service.TransactionService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WithdrawIntegrationTest extends AbstractIntegrationTest {
    private static final BigDecimal INITIAL_BALANCE = new BigDecimal("100.00");
    private static final BigDecimal AMOUNT = new BigDecimal("40.00");
    private static final String IDEMPOTENCY_KEY = "withdraw-test";

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldWithdrawSuccessfully() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        var ownerId = wallet.getUser().getId();

        Transaction saved = transactionService.withdraw(ownerId, AMOUNT, IDEMPOTENCY_KEY);

        assertNotNull(saved.getId());
        Transaction stored = transactionRepository.findById(saved.getId()).orElseThrow();
        BigDecimal expectedBalance = new BigDecimal("60.00");
        assertEquals(expectedBalance, walletRepository.findById(wallet.getId()).orElseThrow().getBalance());
        assertEquals(wallet.getId(), stored.getWallet().getId());
        assertEquals(TransactionType.WITHDRAW, stored.getType());
        assertEquals(AMOUNT, stored.getAmount());
        assertEquals("VND", stored.getCurrency());
        assertEquals(INITIAL_BALANCE, stored.getBalanceBefore());
        assertEquals(expectedBalance, stored.getBalanceAfter());
        assertEquals(IDEMPOTENCY_KEY, stored.getIdempotencyKey());
        assertNotNull(stored.getCreatedAt());
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void shouldWithdrawFromOwnWalletOnly() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        Wallet otherWallet = createWallet("other@example.com", "0987654321");

        Transaction saved = transactionService.withdraw(wallet.getUser().getId(), AMOUNT, IDEMPOTENCY_KEY);

        assertEquals(new BigDecimal("60.00"), walletRepository.findById(wallet.getId()).orElseThrow().getBalance());
        assertWalletUnchanged(otherWallet);
        assertEquals(wallet.getId(), transactionRepository.findById(saved.getId()).orElseThrow().getWallet().getId());
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void shouldRejectWithdrawWhenUserLocked() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        User owner = userRepository.findById(wallet.getUser().getId()).orElseThrow();
        ReflectionTestUtils.setField(owner, "status", UserStatus.LOCKED);
        userRepository.saveAndFlush(owner);

        assertThrows(UserLockedException.class, () -> transactionService.withdraw(owner.getId(), AMOUNT, IDEMPOTENCY_KEY));

        assertWalletUnchanged(wallet);
        assertEquals(UserStatus.LOCKED, userRepository.findById(owner.getId()).orElseThrow().getStatus());
        assertEquals(0L, transactionRepository.count());
    }

    @Test
    void shouldRejectWithdrawWhenWalletLocked() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        wallet.lock();
        Wallet locked = walletRepository.saveAndFlush(wallet);

        assertThrows(WalletLockedException.class,
                () -> transactionService.withdraw(locked.getUser().getId(), AMOUNT, IDEMPOTENCY_KEY));

        assertWalletUnchanged(locked);
        assertEquals(0L, transactionRepository.count());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "0.50", "100000000000000000"})
    void shouldRejectInvalidAmount(BigDecimal amount) {
        Wallet wallet = createWallet("owner@example.com", "0912345678");

        assertThrows(IllegalArgumentException.class,
                () -> transactionService.withdraw(wallet.getUser().getId(), amount, IDEMPOTENCY_KEY));

        assertWalletUnchanged(wallet);
        assertEquals(0L, transactionRepository.count());
    }

    @Test
    void shouldRollbackWhenIdempotencyKeyIsDuplicated() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        var ownerId = wallet.getUser().getId();
        Transaction first = transactionService.withdraw(ownerId, AMOUNT, IDEMPOTENCY_KEY);
        Wallet afterFirstWithdraw = walletRepository.findById(wallet.getId()).orElseThrow();

        DataIntegrityViolationException failure = assertThrows(DataIntegrityViolationException.class,
                () -> transactionService.withdraw(ownerId, AMOUNT, IDEMPOTENCY_KEY));

        assertEquals("23505", assertInstanceOf(SQLException.class, failure.getMostSpecificCause()).getSQLState());
        assertEquals(new BigDecimal("60.00"), afterFirstWithdraw.getBalance());
        assertWalletUnchanged(afterFirstWithdraw);
        assertEquals(1L, transactionRepository.count());
        Transaction stored = transactionRepository.findByWallet_IdAndIdempotencyKey(wallet.getId(), IDEMPOTENCY_KEY)
                .orElseThrow();
        assertEquals(first.getId(), stored.getId());
        assertEquals(AMOUNT, stored.getAmount());
    }

    @Test
    void shouldRollbackWalletAndTransactionTogether() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        var ownerId = wallet.getUser().getId();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Transaction saved = transactionService.withdraw(ownerId, AMOUNT, IDEMPOTENCY_KEY);

            assertEquals(new BigDecimal("60.00"), jdbcTemplate.queryForObject(
                    "SELECT balance FROM public.wallets WHERE id = ?", BigDecimal.class, wallet.getId()));
            assertEquals(1L, jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM public.transactions WHERE id = ?", Long.class, saved.getId()));

            status.setRollbackOnly();
        });

        assertWalletUnchanged(wallet);
        assertEquals(0L, transactionRepository.count());
    }

    @Test
    void shouldIncreaseWalletVersionAfterWithdraw() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        long initialVersion = wallet.getVersion();

        transactionService.withdraw(wallet.getUser().getId(), AMOUNT, IDEMPOTENCY_KEY);

        Wallet reloaded = walletRepository.findById(wallet.getId()).orElseThrow();
        assertEquals(initialVersion + 1, reloaded.getVersion());
        assertEquals(new BigDecimal("60.00"), reloaded.getBalance());
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void shouldWithdrawEntireBalance() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");

        Transaction saved = transactionService.withdraw(wallet.getUser().getId(), INITIAL_BALANCE, IDEMPOTENCY_KEY);

        assertEquals(new BigDecimal("0.00"), walletRepository.findById(wallet.getId()).orElseThrow().getBalance());
        Transaction stored = transactionRepository.findById(saved.getId()).orElseThrow();
        assertEquals(INITIAL_BALANCE, stored.getAmount());
        assertEquals(INITIAL_BALANCE, stored.getBalanceBefore());
        assertEquals(new BigDecimal("0.00"), stored.getBalanceAfter());
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void shouldRejectInsufficientBalance() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");

        assertThrows(InsufficientBalanceException.class, () -> transactionService.withdraw(
                wallet.getUser().getId(), new BigDecimal("101.00"), IDEMPOTENCY_KEY));

        assertWalletUnchanged(wallet);
        assertEquals(0L, transactionRepository.count());
    }

    private Wallet createWallet(String email, String phoneNumber) {
        User owner = userRepository.saveAndFlush(new User(email, phoneNumber));
        Wallet wallet = new Wallet(owner);
        wallet.credit(INITIAL_BALANCE);
        return walletRepository.saveAndFlush(wallet);
    }

    private void assertWalletUnchanged(Wallet before) {
        Wallet after = walletRepository.findById(before.getId()).orElseThrow();
        assertEquals(before.getBalance(), after.getBalance());
        assertEquals(before.getVersion(), after.getVersion());
        assertEquals(before.getStatus(), after.getStatus());
    }
}
