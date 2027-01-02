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
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class IdempotencyConcurrencyIntegrationTest extends AbstractIntegrationTest {
    private static final int WAIT_SECONDS = 10;
    private static final int FUTURE_SECONDS = 30;
    private static final int LOCK_NAMESPACE = 3838;
    private static final int LOCK_KEY = 1;
    private static final String FIRST_KEY = "race-a";
    private static final String SECOND_KEY = "race-b";
    private static final BigDecimal INITIAL_BALANCE = new BigDecimal("100.00");
    private static final BigDecimal FIRST_AMOUNT = new BigDecimal("50.00");
    private static final BigDecimal SECOND_AMOUNT = new BigDecimal("30.00");

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Test
    void shouldReturnSameTransactionWhenConcurrentRequestsUseSameKeyAndPayload() throws Exception {
        Wallet wallet = createWallet();
        Request request = new Request(FIRST_AMOUNT, FIRST_KEY);

        List<Outcome> outcomes = runConcurrentDeposits(wallet.getUser().getId(), request, request);

        Transaction first = outcomes.get(0).transaction();
        Transaction second = outcomes.get(1).transaction();
        assertNotNull(first, () -> "First request failed: " + outcomes.get(0).failure());
        assertNotNull(second, () -> "Second request failed: " + outcomes.get(1).failure());
        assertEquals(first.getId(), second.getId());
        assertEquals(first.getAmount(), second.getAmount());
        assertEquals(first.getBalanceBefore(), second.getBalanceBefore());
        assertEquals(first.getBalanceAfter(), second.getBalanceAfter());
        assertCommittedDeposit(wallet, request, first);
    }

    @Test
    void shouldRejectConcurrentRequestWithSameKeyAndDifferentPayload() throws Exception {
        Wallet wallet = createWallet();
        Request first = new Request(FIRST_AMOUNT, FIRST_KEY);
        Request second = new Request(SECOND_AMOUNT, FIRST_KEY);

        List<Outcome> outcomes = runConcurrentDeposits(wallet.getUser().getId(), first, second);

        assertSingleWinner(wallet, first, second, outcomes, IdempotencyConflictException.class);
    }

    @Test
    void shouldRejectConcurrentRequestWithDifferentKeyAndStaleWalletVersion() throws Exception {
        Wallet wallet = createWallet();
        Request first = new Request(FIRST_AMOUNT, FIRST_KEY);
        Request second = new Request(SECOND_AMOUNT, SECOND_KEY);

        List<Outcome> outcomes = runConcurrentDeposits(wallet.getUser().getId(), first, second);

        int winnerIndex = assertSingleWinner(wallet, first, second, outcomes, OptimisticLockingFailureException.class);
        String losingKey = winnerIndex == 0 ? SECOND_KEY : FIRST_KEY;
        assertTrue(transactionRepository.findByWallet_IdAndIdempotencyKey(wallet.getId(), losingKey).isEmpty());
    }

    private List<Outcome> runConcurrentDeposits(UUID userId, Request first, Request second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            installInsertGate();
            Future<Transaction> firstResult;
            Future<Transaction> secondResult;
            try (Connection gate = dataSource.getConnection()) {
                gate.setAutoCommit(false);
                try {
                    try (Statement statement = gate.createStatement()) {
                        statement.execute("SET LOCAL lock_timeout = '10s'");
                        statement.execute("SELECT pg_advisory_xact_lock(" + LOCK_NAMESPACE + ", " + LOCK_KEY + ")");
                    }
                    firstResult = executor.submit(() -> deposit(userId, first));
                    secondResult = executor.submit(() -> deposit(userId, second));

                    awaitBothInserts(firstResult, secondResult);
                } finally {
                    gate.rollback();
                }
            }

            return List.of(readOutcome(firstResult), readOutcome(secondResult));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS),
                    "Idempotency concurrency workers did not terminate");
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_idempotency_insert_gate ON public.transactions");
            jdbcTemplate.execute("DROP FUNCTION IF EXISTS public.test_idempotency_insert_gate()");
        }
    }

    private Transaction deposit(UUID userId, Request request) {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        return transactionService.deposit(userId, request.amount(), request.key());
    }

    private void installInsertGate() {
        // Reaching this trigger proves the repository lookup missed and the wallet has already been loaded.
        jdbcTemplate.execute("""
                CREATE FUNCTION public.test_idempotency_insert_gate()
                RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    PERFORM set_config('lock_timeout', '20s', true);
                    PERFORM pg_advisory_xact_lock(%d, %d);
                    RETURN NEW;
                END;
                $$;
                """.formatted(LOCK_NAMESPACE, LOCK_KEY));
        jdbcTemplate.execute("""
                CREATE TRIGGER test_idempotency_insert_gate
                BEFORE INSERT ON public.transactions
                FOR EACH ROW
                WHEN (NEW.idempotency_key IN ('race-a', 'race-b'))
                EXECUTE FUNCTION public.test_idempotency_insert_gate()
                """);
    }

    private void awaitBothInserts(Future<Transaction> first, Future<Transaction> second) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        do {
            if (first.isDone() || second.isDone()) {
                Future<Transaction> completed = first.isDone() ? first : second;
                completed.get(1, TimeUnit.SECONDS);
                fail("A request finished before both PostgreSQL inserts reached the gate");
            }
            Integer waiting = jdbcTemplate.queryForObject("""
                    SELECT count(*)::integer
                    FROM pg_locks
                    WHERE locktype = 'advisory'
                      AND database = (SELECT oid FROM pg_database WHERE datname = current_database())
                      AND classid = CAST(? AS oid)
                      AND objid = CAST(? AS oid)
                      AND objsubid = 2
                      AND NOT granted
                    """, Integer.class, LOCK_NAMESPACE, LOCK_KEY);
            if (Integer.valueOf(2).equals(waiting)) {
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(25));
        } while (System.nanoTime() < deadline && !Thread.currentThread().isInterrupted());
        fail("PostgreSQL did not report two inserts waiting at the advisory lock");
    }

    private Outcome readOutcome(Future<Transaction> result) throws Exception {
        try {
            return new Outcome(result.get(FUTURE_SECONDS, TimeUnit.SECONDS), null);
        } catch (ExecutionException failure) {
            return new Outcome(null, failure.getCause());
        }
    }

    private int assertSingleWinner(Wallet wallet, Request first, Request second, List<Outcome> outcomes,
                                   Class<? extends RuntimeException> expectedFailure) {
        assertEquals(1L, outcomes.stream().filter(outcome -> outcome.transaction() != null).count());
        int winnerIndex = outcomes.get(0).transaction() != null ? 0 : 1;
        assertInstanceOf(expectedFailure, outcomes.get(1 - winnerIndex).failure());
        assertCommittedDeposit(wallet, winnerIndex == 0 ? first : second, outcomes.get(winnerIndex).transaction());
        return winnerIndex;
    }

    private void assertCommittedDeposit(Wallet before, Request request, Transaction result) {
        Wallet after = walletRepository.findById(before.getId()).orElseThrow();
        BigDecimal expectedBalance = INITIAL_BALANCE.add(request.amount());
        assertEquals(expectedBalance, after.getBalance());
        assertEquals(before.getVersion() + 1, after.getVersion());
        assertEquals(1L, transactionRepository.count());

        Transaction stored = transactionRepository.findByWallet_IdAndIdempotencyKey(before.getId(), request.key())
                .orElseThrow();
        assertEquals(result.getId(), stored.getId());
        assertEquals(request.amount(), stored.getAmount());
        assertEquals(INITIAL_BALANCE, stored.getBalanceBefore());
        assertEquals(expectedBalance, stored.getBalanceAfter());
    }

    private Wallet createWallet() {
        User owner = userRepository.saveAndFlush(new User("owner@example.com", "0912345678"));
        Wallet wallet = new Wallet(owner);
        wallet.credit(INITIAL_BALANCE);
        return walletRepository.saveAndFlush(wallet);
    }

    private record Request(BigDecimal amount, String key) {}

    private record Outcome(Transaction transaction, Throwable failure) {}
}
