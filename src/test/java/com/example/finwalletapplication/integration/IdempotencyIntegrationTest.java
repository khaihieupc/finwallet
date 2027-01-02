package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.common.exception.IdempotencyConflictException;
import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.repository.TransactionRepository;
import com.example.finwalletapplication.transaction.service.TransactionService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdempotencyIntegrationTest extends AbstractIntegrationTest {
    private static final String KEY = "request-key";
    private static final BigDecimal AMOUNT = new BigDecimal("50.00");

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
    void shouldRejectSameKeyWithDifferentAmount() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        UUID ownerId = wallet.getUser().getId();
        Transaction original = transactionService.deposit(ownerId, AMOUNT, KEY);
        Wallet before = reloadWallet(wallet.getId());

        assertThrows(IdempotencyConflictException.class,
                () -> transactionService.deposit(ownerId, AMOUNT.add(BigDecimal.ONE), KEY));

        assertWalletUnchanged(before);
        assertOriginalStored(original, wallet.getId());
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void shouldRejectSameKeyWithDifferentTransactionType() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        UUID ownerId = wallet.getUser().getId();
        Transaction original = transactionService.deposit(ownerId, AMOUNT, KEY);
        Wallet before = reloadWallet(wallet.getId());

        assertThrows(IdempotencyConflictException.class, () -> transactionService.withdraw(ownerId, AMOUNT, KEY));

        assertWalletUnchanged(before);
        assertOriginalStored(original, wallet.getId());
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void shouldAllowSameKeyForDifferentWallets() {
        Wallet first = createWallet("owner@example.com", "0912345678");
        Wallet second = createWallet("other@example.com", "0987654321");

        Transaction firstDeposit = transactionService.deposit(first.getUser().getId(), AMOUNT, KEY);
        Transaction secondDeposit = transactionService.deposit(second.getUser().getId(), AMOUNT.add(BigDecimal.ONE), KEY);

        assertNotEquals(firstDeposit.getId(), secondDeposit.getId());
        assertOriginalStored(firstDeposit, first.getId());
        assertOriginalStored(secondDeposit, second.getId());
        assertEquals(new BigDecimal("150.00"), reloadWallet(first.getId()).getBalance());
        assertEquals(new BigDecimal("151.00"), reloadWallet(second.getId()).getBalance());
        assertEquals(2L, transactionRepository.count());
    }

    @Test
    void shouldReplayTransactionWhenWalletLocked() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        UUID ownerId = wallet.getUser().getId();
        Transaction original = transactionService.deposit(ownerId, AMOUNT, KEY);
        Wallet locked = reloadWallet(wallet.getId());
        locked.lock();
        Wallet before = walletRepository.saveAndFlush(locked);
        assertTrue(before.isLocked());

        Transaction replay = transactionService.deposit(ownerId, AMOUNT, KEY);

        assertSameSnapshot(original, replay);
        assertWalletUnchanged(before);
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void shouldReplayWithdrawWhenBalanceIsInsufficient() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        UUID ownerId = wallet.getUser().getId();
        BigDecimal largeAmount = new BigDecimal("80.00");
        Transaction original = transactionService.withdraw(ownerId, largeAmount, KEY);
        Wallet before = reloadWallet(wallet.getId());
        assertEquals(new BigDecimal("20.00"), before.getBalance());

        Transaction replay = transactionService.withdraw(ownerId, largeAmount, KEY);

        assertSameSnapshot(original, replay);
        assertWalletUnchanged(before);
        assertEquals(1L, transactionRepository.count());
    }

    @Test
    void shouldReturnOriginalSnapshotAfterSubsequentTransaction() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        UUID ownerId = wallet.getUser().getId();
        Transaction original = transactionService.deposit(ownerId, AMOUNT, KEY);
        transactionService.deposit(ownerId, new BigDecimal("25.00"), "subsequent-request");
        Wallet before = reloadWallet(wallet.getId());

        Transaction replay = transactionService.deposit(ownerId, AMOUNT, KEY);

        assertSameSnapshot(original, replay);
        assertEquals(new BigDecimal("150.00"), replay.getBalanceAfter());
        assertEquals(new BigDecimal("175.00"), before.getBalance());
        assertWalletUnchanged(before);
        assertEquals(2L, transactionRepository.count());
    }

    @Test
    void shouldAllowKeyReuseAfterTransactionRollback() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        UUID ownerId = wallet.getUser().getId();
        UUID rolledBackId = new TransactionTemplate(transactionManager).execute(status -> {
            Transaction pending = transactionService.deposit(ownerId, AMOUNT, KEY);
            assertEquals(1L, transactionRepository.count());
            status.setRollbackOnly();
            return pending.getId();
        });
        assertNotNull(rolledBackId);
        assertWalletUnchanged(wallet);
        assertTrue(transactionRepository.findByWallet_IdAndIdempotencyKey(wallet.getId(), KEY).isEmpty());
        assertEquals(0L, transactionRepository.count());

        Transaction committed = transactionService.deposit(ownerId, AMOUNT, KEY);

        assertNotEquals(rolledBackId, committed.getId());
        assertOriginalStored(committed, wallet.getId());
        Wallet updated = reloadWallet(wallet.getId());
        assertEquals(new BigDecimal("150.00"), updated.getBalance());
        assertEquals(wallet.getVersion() + 1, updated.getVersion());
        assertEquals(1L, transactionRepository.count());
    }

    private Wallet createWallet(String email, String phoneNumber) {
        User owner = userRepository.saveAndFlush(new User(email, phoneNumber));
        Wallet wallet = new Wallet(owner);
        wallet.credit(new BigDecimal("100.00"));
        return walletRepository.saveAndFlush(wallet);
    }

    private Wallet reloadWallet(UUID walletId) {
        return walletRepository.findById(walletId).orElseThrow();
    }

    private void assertWalletUnchanged(Wallet before) {
        Wallet after = reloadWallet(before.getId());
        assertEquals(before.getBalance(), after.getBalance());
        assertEquals(before.getVersion(), after.getVersion());
        assertEquals(before.getStatus(), after.getStatus());
    }

    private void assertOriginalStored(Transaction original, UUID walletId) {
        Transaction stored = transactionRepository.findByWallet_IdAndIdempotencyKey(walletId, KEY).orElseThrow();
        assertSameSnapshot(original, stored);
    }

    private void assertSameSnapshot(Transaction expected, Transaction actual) {
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.getAmount(), actual.getAmount());
        assertEquals(expected.getBalanceBefore(), actual.getBalanceBefore());
        assertEquals(expected.getBalanceAfter(), actual.getBalanceAfter());
    }
}
