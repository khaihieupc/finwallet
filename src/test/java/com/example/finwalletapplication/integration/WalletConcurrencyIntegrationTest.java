package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import com.example.finwalletapplication.wallet.service.WalletService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WalletConcurrencyIntegrationTest extends AbstractIntegrationTest {
    private static final int WAIT_SECONDS = 10;
    private static final int FUTURE_SECONDS = 30;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private WalletService walletService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldRejectConcurrentLockUsingStaleWalletVersion() throws Exception {
        Wallet before = createWallet(createOwner());

        assertStaleUpdateRejected(before.getId(), before.getVersion(), Wallet::lock, () -> {});

        assertCommittedTransition(before, WalletStatus.LOCKED);
        assertEquals(1L, walletRepository.count());
    }

    @Test
    void shouldRejectConcurrentUnlockUsingStaleWalletVersion() throws Exception {
        Wallet wallet = createWallet(createOwner());
        wallet.lock();
        walletRepository.saveAndFlush(wallet);
        Wallet before = reloadWallet(wallet.getId());

        assertStaleUpdateRejected(before.getId(), before.getVersion(), Wallet::unlock, () -> {});

        assertCommittedTransition(before, WalletStatus.ACTIVE);
        assertEquals(1L, walletRepository.count());
    }

    @Test
    void shouldRollbackAllChangesWhenWalletVersionConflictOccurs() throws Exception {
        Wallet target = createWallet(createOwner());
        User otherOwner = createUser("other@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet other = new Wallet(otherOwner);
        other.credit(new BigDecimal("250000.00"));
        Wallet otherBefore = reloadWallet(walletRepository.saveAndFlush(other).getId());
        UUID otherId = otherBefore.getId();
        long otherVersion = otherBefore.getVersion();

        assertStaleUpdateRejected(target.getId(), target.getVersion(), Wallet::lock, () -> {
            Wallet otherWallet = entityManager.find(Wallet.class, otherId);
            otherWallet.lock();
            walletRepository.flush();

            Boolean updated = jdbcTemplate.queryForObject("""
                    SELECT status = 'LOCKED' AND version = ?
                    FROM public.wallets WHERE id = ?
                    """, Boolean.class, otherVersion + 1, otherId);
            assertEquals(Boolean.TRUE, updated, "The second wallet must be updated inside the losing transaction");
        });

        assertCommittedTransition(target, WalletStatus.LOCKED);
        Wallet otherAfter = reloadWallet(otherId);
        assertPreservedWalletData(otherBefore, otherAfter);
        assertEquals(WalletStatus.ACTIVE, otherAfter.getStatus());
        assertEquals(otherVersion, otherAfter.getVersion());
        assertEquals(otherBefore.getUpdatedAt(), otherAfter.getUpdatedAt());
        assertEquals(2L, walletRepository.count());
    }

    @Test
    void shouldReturnConflictWhenConcurrentLockModifiesWallet() throws Exception {
        Wallet before = createWallet(createOwner());
        User admin = createAdmin();

        assertConflict(runHttpConflict(before.getId(), before.getVersion(), admin.getId(),
                generateAccessToken(admin), WalletStatus.LOCKED));

        assertCommittedTransition(before, WalletStatus.LOCKED);
        assertEquals(1L, walletRepository.count());
    }

    @Test
    void shouldReturnConflictWhenConcurrentUnlockModifiesWallet() throws Exception {
        Wallet wallet = createWallet(createOwner());
        wallet.lock();
        walletRepository.saveAndFlush(wallet);
        Wallet before = reloadWallet(wallet.getId());
        User admin = createAdmin();

        assertConflict(runHttpConflict(before.getId(), before.getVersion(), admin.getId(),
                generateAccessToken(admin), WalletStatus.ACTIVE));

        assertCommittedTransition(before, WalletStatus.ACTIVE);
        assertEquals(1L, walletRepository.count());
    }

    @Test
    void shouldAllowWalletOperationAfterOptimisticLockConflict() throws Exception {
        Wallet before = createWallet(createOwner());
        User admin = createAdmin();
        UUID walletId = before.getId();
        String accessToken = generateAccessToken(admin);
        assertEquals(WalletStatus.ACTIVE, before.getStatus());

        assertConflict(runHttpConflict(walletId, before.getVersion(), admin.getId(), accessToken, WalletStatus.LOCKED));
        Wallet locked = assertCommittedTransition(before, WalletStatus.LOCKED);

        lockWallet(walletId, accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LOCKED"));
        Wallet afterRetry = reloadWallet(walletId);
        assertPreservedWalletData(locked, afterRetry);
        assertEquals(WalletStatus.LOCKED, afterRetry.getStatus());
        assertEquals(locked.getVersion(), afterRetry.getVersion());
        assertEquals(locked.getUpdatedAt(), afterRetry.getUpdatedAt());

        unlockWallet(walletId, accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        Wallet unlocked = assertCommittedTransition(afterRetry, WalletStatus.ACTIVE);

        lockWallet(walletId, accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LOCKED"));
        assertCommittedTransition(unlocked, WalletStatus.LOCKED);
        assertEquals(1L, walletRepository.count());
    }

    private void assertStaleUpdateRejected(UUID walletId, long originalVersion, Consumer<Wallet> update,
                                           Runnable beforeLosingUpdate) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch bothLoaded = new CountDownLatch(2);
        CountDownLatch winnerCommitted = new CountDownLatch(1);
        try {
            Future<?> winner = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                Wallet wallet = loadForUpdateTest(walletId, originalVersion);
                bothLoaded.countDown();
                await(bothLoaded, "both transactions to read the original version");
                update.accept(wallet);
                walletRepository.flush();
            }));

            Future<?> loser = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                Wallet staleWallet = loadForUpdateTest(walletId, originalVersion);
                bothLoaded.countDown();
                await(winnerCommitted, "the winning transaction to commit");
                beforeLosingUpdate.run();
                update.accept(staleWallet);
                walletRepository.flush();
            }));

            winner.get(FUTURE_SECONDS, TimeUnit.SECONDS);
            winnerCommitted.countDown();
            ExecutionException failure = assertThrows(ExecutionException.class,
                    () -> loser.get(FUTURE_SECONDS, TimeUnit.SECONDS));
            assertInstanceOf(OptimisticLockingFailureException.class, failure.getCause());
        } finally {
            while (bothLoaded.getCount() > 0) {
                bothLoaded.countDown();
            }
            winnerCommitted.countDown();
            shutdown(executor);
        }
    }

    private ResultActions runHttpConflict(UUID walletId, long originalVersion, UUID adminId, String accessToken,
                                          WalletStatus targetStatus) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch updateFlushed = new CountDownLatch(1);
        CountDownLatch allowCommit = new CountDownLatch(1);
        AtomicInteger holderPid = new AtomicInteger();
        try {
            Future<?> holder = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                Wallet wallet = loadForUpdateTest(walletId, originalVersion);
                assertEquals("read committed", jdbcTemplate.queryForObject("SHOW transaction_isolation", String.class));
                Integer pid = jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class);
                assertNotNull(pid);
                holderPid.set(pid);

                updateAsAdmin(adminId, walletId, targetStatus);
                assertEquals(targetStatus, wallet.getStatus());
                assertEquals(originalVersion + 1, wallet.getVersion());

                updateFlushed.countDown();
                await(allowCommit, "permission to commit the flushed wallet update", FUTURE_SECONDS);
            }));

            await(updateFlushed, "the first wallet update to be flushed");
            Future<ResultActions> request = executor.submit(() -> targetStatus == WalletStatus.LOCKED
                    ? lockWallet(walletId, accessToken) : unlockWallet(walletId, accessToken));
            awaitBlockedWalletUpdate(holderPid.get(), request);
            allowCommit.countDown();

            holder.get(FUTURE_SECONDS, TimeUnit.SECONDS);
            return request.get(FUTURE_SECONDS, TimeUnit.SECONDS);
        } finally {
            allowCommit.countDown();
            shutdown(executor);
        }
    }

    private Wallet loadForUpdateTest(UUID walletId, long originalVersion) {
        jdbcTemplate.execute("SET LOCAL statement_timeout = '20s'");
        Wallet wallet = entityManager.find(Wallet.class, walletId);
        assertNotNull(wallet);
        assertEquals(originalVersion, wallet.getVersion());
        return wallet;
    }

    private void updateAsAdmin(UUID adminId, UUID walletId, WalletStatus targetStatus) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                adminId, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        SecurityContextHolder.setContext(context);
        try {
            if (targetStatus == WalletStatus.LOCKED) {
                walletService.lockWallet(adminId, walletId);
            } else {
                walletService.unlockWallet(adminId, walletId);
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void awaitBlockedWalletUpdate(int holderPid, Future<ResultActions> request) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        do {
            if (request.isDone()) {
                int statusCode = request.get(1, TimeUnit.SECONDS).andReturn().getResponse().getStatus();
                fail("Wallet request finished with HTTP " + statusCode + " before PostgreSQL reported a blocked UPDATE");
            }
            List<Integer> blocked = jdbcTemplate.queryForList("""
                    SELECT pid
                    FROM pg_stat_activity
                    WHERE wait_event_type = 'Lock'
                      AND query ILIKE '%update%'
                      AND query ILIKE '%wallets%'
                      AND ? = ANY(pg_blocking_pids(pid))
                    """, Integer.class, holderPid);
            if (!blocked.isEmpty()) {
                assertEquals(1, blocked.size());
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(25));
        } while (System.nanoTime() < deadline && !Thread.currentThread().isInterrupted());

        fail("PostgreSQL did not report a wallet UPDATE blocked by backend " + holderPid);
    }

    private void assertConflict(ResultActions response) throws Exception {
        response.andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Wallet was modified concurrently"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(result -> assertInstanceOf(OptimisticLockingFailureException.class,
                        result.getResolvedException()));
    }

    private Wallet assertCommittedTransition(Wallet before, WalletStatus expectedStatus) {
        Wallet after = reloadWallet(before.getId());
        assertPreservedWalletData(before, after);
        assertEquals(expectedStatus, after.getStatus());
        assertEquals(before.getVersion() + 1, after.getVersion());
        return after;
    }

    private User createOwner() {
        return createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
    }

    private User createAdmin() {
        return createUser("admin@example.com", "0901234567", UserRole.ADMIN);
    }

    private User createUser(String email, String phoneNumber, UserRole role) {
        User user = new User(email, phoneNumber);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        ReflectionTestUtils.setField(user, "role", role);
        return userRepository.saveAndFlush(user);
    }

    private Wallet createWallet(User user) {
        Wallet wallet = new Wallet(user);
        wallet.credit(new BigDecimal("150000.00"));
        return reloadWallet(walletRepository.saveAndFlush(wallet).getId());
    }

    private Wallet reloadWallet(UUID walletId) {
        return walletRepository.findById(walletId).orElseThrow();
    }

    private String generateAccessToken(User user) {
        return jwtService.generateAccessToken(user);
    }

    private ResultActions lockWallet(UUID walletId, String accessToken) throws Exception {
        return mockMvc.perform(patch("/api/admin/wallets/{walletId}/lock", walletId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private ResultActions unlockWallet(UUID walletId, String accessToken) throws Exception {
        return mockMvc.perform(patch("/api/admin/wallets/{walletId}/unlock", walletId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private void assertPreservedWalletData(Wallet before, Wallet after) {
        assertEquals(before.getId(), after.getId());
        assertEquals(before.getUser().getId(), after.getUser().getId());
        assertEquals(before.getBalance(), after.getBalance());
        assertEquals(before.getCurrency(), after.getCurrency());
        assertEquals(before.getCreatedAt(), after.getCreatedAt());
    }

    private void await(CountDownLatch latch, String phase) {
        await(latch, phase, WAIT_SECONDS);
    }

    private void await(CountDownLatch latch, String phase, int timeoutSeconds) {
        try {
            assertTrue(latch.await(timeoutSeconds, TimeUnit.SECONDS), () -> "Timed out waiting for " + phase);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            fail("Interrupted while waiting for " + phase, exception);
        }
    }

    private void shutdown(ExecutorService executor) throws InterruptedException {
        executor.shutdown();
        if (!executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS)) {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS),
                    "Wallet concurrency workers did not terminate");
        }
    }
}
