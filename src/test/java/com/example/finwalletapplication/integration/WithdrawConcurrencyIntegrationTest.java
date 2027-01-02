package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.common.exception.InsufficientBalanceException;
import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.repository.TransactionRepository;
import com.example.finwalletapplication.transaction.service.TransactionService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class WithdrawConcurrencyIntegrationTest extends AbstractIntegrationTest {
    private static final int WAIT_SECONDS = 10;
    private static final int FUTURE_SECONDS = 30;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionService transactionService;
    @Autowired
    private WalletRepository walletRepository;
    @Autowired
    private TransactionRepository transactionRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldPreventDoubleSpendingWhenConcurrentWithdrawalsOccur() throws Exception {
        BigDecimal initialBalance = new BigDecimal("100000.00");
        BigDecimal winnerAmount = new BigDecimal("80000.00");
        BigDecimal loserAmount = new BigDecimal("80000.00");
        String winnerKey = "withdraw-a";
        String loserKey = "withdraw-b";
        User owner = userRepository.saveAndFlush(new User("owner@example.com", "0912345678"));
        Wallet wallet = new Wallet(owner);
        wallet.credit(initialBalance);
        Wallet savedWallet = walletRepository.saveAndFlush(wallet);
        UUID walletId = savedWallet.getId();
        UUID ownerId = owner.getId();
        long initialVersion = savedWallet.getVersion();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch bothLoaded = new CountDownLatch(2);
        CountDownLatch winnerCommitted = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setTimeout(FUTURE_SECONDS);
        Transaction committed;
        try {
            Future<Transaction> winner = executor.submit(() -> transaction.execute(status -> {
                loadWalletAtVersion(walletId, initialVersion);
                bothLoaded.countDown();
                await(bothLoaded, "both workers to read the same wallet version");
                return transactionService.withdraw(ownerId, winnerAmount, winnerKey);
            }));

            Future<Transaction> loser = executor.submit(() -> transaction.execute(status -> {
                loadWalletAtVersion(walletId, initialVersion);
                bothLoaded.countDown();
                await(winnerCommitted, "the winning withdrawal to commit");
                return transactionService.withdraw(ownerId, loserAmount, loserKey);
            }));

            committed = winner.get(FUTURE_SECONDS, TimeUnit.SECONDS);
            winnerCommitted.countDown();
            ExecutionException failure = assertThrows(ExecutionException.class,
                    () -> loser.get(FUTURE_SECONDS, TimeUnit.SECONDS));
            assertInstanceOf(OptimisticLockingFailureException.class, failure.getCause());
        } finally {
            executor.shutdownNow();
            bothLoaded.countDown();
            bothLoaded.countDown();
            winnerCommitted.countDown();
            shutdown(executor);
        }

        assertNotNull(committed);
        BigDecimal expectedBalance = new BigDecimal("20000.00");
        Wallet reloaded = walletRepository.findById(walletId).orElseThrow();
        assertEquals(expectedBalance, reloaded.getBalance());
        assertEquals(initialVersion + 1, reloaded.getVersion());
        assertEquals(1L, transactionRepository.count());

        Transaction stored = transactionRepository.findByWallet_IdAndIdempotencyKey(walletId, winnerKey).orElseThrow();
        assertEquals(committed.getId(), stored.getId());
        assertEquals(winnerAmount, stored.getAmount());
        assertEquals(initialBalance, stored.getBalanceBefore());
        assertEquals(expectedBalance, stored.getBalanceAfter());
        assertTrue(transactionRepository.findByWallet_IdAndIdempotencyKey(walletId, loserKey).isEmpty());

        String retryKey = "withdraw-retry";
        assertThrows(InsufficientBalanceException.class,
                () -> transactionService.withdraw(ownerId, loserAmount, retryKey));

        Wallet afterRetry = walletRepository.findById(walletId).orElseThrow();
        assertEquals(expectedBalance, afterRetry.getBalance());
        assertEquals(initialVersion + 1, afterRetry.getVersion());
        assertEquals(1L, transactionRepository.count());
        assertTrue(transactionRepository.findByWallet_IdAndIdempotencyKey(walletId, retryKey).isEmpty());
    }

    private void loadWalletAtVersion(UUID walletId, long expectedVersion) {
        Wallet wallet = entityManager.find(Wallet.class, walletId);
        assertNotNull(wallet);
        assertEquals(expectedVersion, wallet.getVersion());
    }

    private void await(CountDownLatch latch, String phase) {
        try {
            assertTrue(latch.await(WAIT_SECONDS, TimeUnit.SECONDS), () -> "Timed out waiting for " + phase);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            fail("Interrupted while waiting for " + phase, exception);
        }
    }

    private void shutdown(ExecutorService executor) throws InterruptedException {
        assertTrue(executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS),
                "Withdraw concurrency workers did not terminate");
    }
}
