package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.auth.dto.LoginRequest;
import com.example.finwalletapplication.auth.dto.LogoutRequest;
import com.example.finwalletapplication.auth.dto.RefreshTokenRequest;
import com.example.finwalletapplication.auth.entity.RefreshToken;
import com.example.finwalletapplication.auth.entity.RefreshTokenFamily;
import com.example.finwalletapplication.auth.repository.RefreshTokenFamilyRepository;
import com.example.finwalletapplication.auth.repository.RefreshTokenRepository;
import com.example.finwalletapplication.auth.service.RefreshTokenRotationStatus;
import com.example.finwalletapplication.auth.service.RefreshTokenService;
import com.example.finwalletapplication.auth.service.RefreshTokenTransactionService;
import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RefreshTokenConcurrencyIntegrationTest extends AbstractIntegrationTest {
    private static final String EMAIL = "user@example.com";
    private static final String PASSWORD = "Password123!";
    private static final int LATCH_TIMEOUT_SECONDS = 10;
    private static final int FUTURE_TIMEOUT_SECONDS = 30;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository tokenRepository;

    @Autowired
    private RefreshTokenFamilyRepository familyRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private RefreshTokenTransactionService refreshTokenTransactionService;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Test
    void shouldAllowOnlyOneRotationWhenRefreshingSameTokenConcurrently() throws Exception {
        User user = createUser();
        String originalRawToken = login();

        List<ResultActions> responses = runConcurrently(
                () -> refresh(originalRawToken), () -> refresh(originalRawToken));

        assertEquals(List.of(200, 401), responses.stream().map(this::httpStatus).sorted().toList());
        ResultActions success = httpStatus(responses.getFirst()) == 200 ? responses.getFirst() : responses.getLast();
        ResultActions rejected = httpStatus(responses.getFirst()) == 401 ? responses.getFirst() : responses.getLast();
        assertInvalidRefreshToken(rejected);
        String replacementRawToken = assertSuccessfulRefresh(success, user.getId());

        RefreshToken original = findToken(originalRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        assertRotationLink(original, replacement);
        assertRevokedFamily(replacement);
        assertInvalidRefreshToken(refresh(replacementRawToken));
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldPreserveFamilyConsistencyDuringConcurrentRefreshAndReuse() throws Exception {
        User user = createUser();
        String firstRawToken = login();
        String secondRawToken = assertSuccessfulRefresh(refresh(firstRawToken), user.getId());
        Instant firstRevokedAt = findToken(firstRawToken).getRevokedAt();
        assertNotNull(firstRevokedAt);

        List<ResultActions> responses = runConcurrently(
                () -> refresh(secondRawToken), () -> refresh(firstRawToken));

        ResultActions refreshResponse = responses.getFirst();
        assertInvalidRefreshToken(responses.getLast());
        RefreshToken first = findToken(firstRawToken);
        RefreshToken second = findToken(secondRawToken);
        assertRotationLink(first, second);
        assertEquals(firstRevokedAt, first.getRevokedAt());
        assertRevokedFamily(second);

        if (httpStatus(refreshResponse) == 200) {
            String thirdRawToken = assertSuccessfulRefresh(refreshResponse, user.getId());
            RefreshToken third = findToken(thirdRawToken);
            assertRotationLink(second, third);
            assertTrue(third.isRevoked());
            assertNull(third.getReplacedByToken());
            assertInvalidRefreshToken(refresh(thirdRawToken));
            assertBusinessTableCounts(1, 0, 3, 1);
        } else {
            assertInvalidRefreshToken(refreshResponse);
            assertNull(second.getReplacedByToken());
            assertBusinessTableCounts(1, 0, 2, 1);
        }
    }

    @Test
    void shouldRevokeReplacementTokenWhenLogoutFollowsConcurrentRefresh() throws Exception {
        User user = createUser();
        String originalRawToken = login();
        UUID familyId = findToken(originalRawToken).getFamilyId();

        var result = runWithFamilyLock(familyId, family -> {},
                transaction -> refreshTokenTransactionService.executeRefresh(originalRawToken),
                () -> logout(originalRawToken));

        assertEquals(RefreshTokenRotationStatus.SUCCESS, result.first().status());
        var response = result.first().response();
        assertTrue(jwtService.validateToken(response.getAccessToken()));
        assertEquals(user.getId().toString(), jwtService.extractClaims(response.getAccessToken()).getSubject());
        assertSuccessfulLogout(result.second());

        RefreshToken original = findToken(originalRawToken);
        RefreshToken replacement = findToken(response.getRefreshToken());
        assertRotationLink(original, replacement);
        assertEquals(familyId, replacement.getFamilyId());
        assertRevokedFamily(replacement);
        assertInvalidRefreshToken(refresh(response.getRefreshToken()));
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldRejectRefreshWhenConcurrentLogoutAcquiresLockFirst() throws Exception {
        createUser();
        String rawToken = login();
        RefreshToken original = findToken(rawToken);

        var result = runWithFamilyLock(original.getFamilyId(), family -> {},
                transaction -> {
                    refreshTokenService.revokeTokenFamilyByRawToken(rawToken);
                    return null;
                },
                () -> refresh(rawToken));

        assertInvalidRefreshToken(result.second());
        RefreshToken reloaded = findToken(rawToken);
        assertEquals(original.getId(), reloaded.getId());
        assertFalse(reloaded.isRotated());
        assertNull(reloaded.getReplacedByToken());
        assertRevokedFamily(reloaded);
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldBlockSecondTransactionWhileFamilyLockIsHeld() throws Exception {
        createUser();
        String rawToken = login();
        UUID familyId = findToken(rawToken).getFamilyId();

        var result = runWithFamilyLock(familyId, family -> {}, transaction -> null,
                () -> readFamilyWithLock(familyId));

        assertEquals(result.blockedPid(), result.second().pid());
        assertEquals(familyId, result.second().familyId());
        assertNull(result.second().revokedAt());
        assertTrue(findToken(rawToken).isActive());
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldReleaseFamilyLockAfterTransactionRollback() throws Exception {
        User user = createUser();
        String rawToken = login();
        RefreshToken original = findToken(rawToken);
        UUID familyId = original.getFamilyId();
        assertTrue(original.isActive());
        assertTrue(findFamily(original).isActive());

        var result = runWithFamilyLock(familyId, family -> {
            family.revoke();
            familyRepository.flush();
            assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject("""
                    SELECT revoked_at IS NOT NULL FROM public.refresh_token_families WHERE id = ?
                    """, Boolean.class, familyId));
        }, transaction -> {
            transaction.setRollbackOnly();
            return null;
        }, () -> readFamilyWithLock(familyId));

        assertEquals(result.blockedPid(), result.second().pid());
        assertEquals(familyId, result.second().familyId());
        assertNull(result.second().revokedAt());
        RefreshToken reloaded = findToken(rawToken);
        assertTrue(reloaded.isActive());
        assertTrue(findFamily(reloaded).isActive());
        assertNull(findFamily(reloaded).getRevokedAt());
        assertBusinessTableCounts(1, 0, 1, 1);

        String replacementRawToken = assertSuccessfulRefresh(refresh(rawToken), user.getId());
        RefreshToken replacement = findToken(replacementRawToken);
        assertRotationLink(findToken(rawToken), replacement);
        assertTrue(replacement.isActive());
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    private List<ResultActions> runConcurrently(Callable<ResultActions> firstRequest,
                                                Callable<ResultActions> secondRequest) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<ResultActions> first = executor.submit(() -> {
                ready.countDown();
                await(start, "start");
                return firstRequest.call();
            });
            Future<ResultActions> second = executor.submit(() -> {
                ready.countDown();
                await(start, "start");
                return secondRequest.call();
            });

            await(ready, "both requests ready");
            start.countDown();
            return List.of(first.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    second.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            start.countDown();
            shutdown(executor);
        }
    }

    private <A, B> OrderedResult<A, B> runWithFamilyLock(
            UUID familyId, Consumer<RefreshTokenFamily> prepare,
            Function<TransactionStatus, A> finish, Callable<B> competingRequest) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);
        // Publish the PID while the transaction is still holding the lock.
        AtomicInteger holderPid = new AtomicInteger();
        try {
            Future<A> holder = executor.submit(() -> new TransactionTemplate(transactionManager).execute(transaction -> {
                int pid = transactionPid();
                RefreshTokenFamily family = familyRepository.findByIdForUpdate(familyId).orElseThrow();
                prepare.accept(family);
                holderPid.set(pid);
                lockAcquired.countDown();
                await(releaseLock, "release family lock", FUTURE_TIMEOUT_SECONDS);
                return finish.apply(transaction);
            }));

            await(lockAcquired, "family lock acquired");
            Future<B> waiter = executor.submit(competingRequest);
            int blockedPid = awaitBlockedBackend(holderPid.get(), waiter);
            releaseLock.countDown();

            return new OrderedResult<>(holder.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    waiter.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS), blockedPid);
        } finally {
            releaseLock.countDown();
            shutdown(executor);
        }
    }

    private int awaitBlockedBackend(int holderPid, Future<?> waiter) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(LATCH_TIMEOUT_SECONDS);
        do {
            if (waiter.isDone()) {
                waiter.get(1, TimeUnit.SECONDS);
                return fail("Competing operation completed before PostgreSQL reported a lock wait");
            }
            List<Integer> blockedPids = jdbcTemplate.queryForList("""
                    SELECT pid
                    FROM pg_stat_activity
                    WHERE wait_event_type = 'Lock'
                      AND query ILIKE '%refresh_token_families%'
                      AND ? = ANY(pg_blocking_pids(pid))
                    """, Integer.class, holderPid);
            if (!blockedPids.isEmpty()) {
                assertEquals(1, blockedPids.size());
                return blockedPids.getFirst();
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(25));
        } while (System.nanoTime() < deadline && !Thread.currentThread().isInterrupted());
        return fail("PostgreSQL did not report a backend blocked by family lock holder " + holderPid);
    }

    private LockedFamily readFamilyWithLock(UUID familyId) {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            int pid = transactionPid();
            RefreshTokenFamily family = familyRepository.findByIdForUpdate(familyId).orElseThrow();
            return new LockedFamily(pid, family.getId(), family.getRevokedAt());
        });
    }

    private int transactionPid() {
        jdbcTemplate.execute("SET LOCAL statement_timeout = '20s'");
        assertEquals("read committed", jdbcTemplate.queryForObject("SHOW transaction_isolation", String.class));
        Integer pid = jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class);
        assertNotNull(pid);
        return pid;
    }

    private void await(CountDownLatch latch, String phase) {
        await(latch, phase, LATCH_TIMEOUT_SECONDS);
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
        if (!executor.awaitTermination(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Concurrency workers did not terminate");
        }
    }

    private User createUser() {
        User user = new User(EMAIL, "0912345678");
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        return userRepository.saveAndFlush(user);
    }

    private String login() throws Exception {
        ResultActions response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(EMAIL, PASSWORD))))
                .andExpect(status().isOk());
        return responseToken(response, "refreshToken");
    }

    private ResultActions refresh(String rawToken) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RefreshTokenRequest(rawToken))));
    }

    private ResultActions logout(String rawToken) throws Exception {
        return mockMvc.perform(post("/api/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LogoutRequest(rawToken))));
    }

    private RefreshToken findToken(String rawToken) throws NoSuchAlgorithmException {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
        return tokenRepository.findByTokenHash(HexFormat.of().formatHex(hash)).orElseThrow();
    }

    private RefreshTokenFamily findFamily(RefreshToken token) {
        return familyRepository.findById(token.getFamilyId()).orElseThrow();
    }

    private String responseToken(ResultActions response, String fieldName) throws Exception {
        String body = response.andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(body).path("data").path(fieldName).asString("");
        assertFalse(token.isBlank(), () -> "Expected a non-blank data." + fieldName);
        return token;
    }

    private int httpStatus(ResultActions response) {
        return response.andReturn().getResponse().getStatus();
    }

    private String assertSuccessfulRefresh(ResultActions response, UUID userId) throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));
        String accessToken = responseToken(response, "accessToken");
        assertTrue(jwtService.validateToken(accessToken));
        assertEquals(userId.toString(), jwtService.extractClaims(accessToken).getSubject());
        return responseToken(response, "refreshToken");
    }

    private void assertSuccessfulLogout(ResultActions response) throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    private void assertInvalidRefreshToken(ResultActions response) throws Exception {
        response.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid refresh token"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    private void assertRotationLink(RefreshToken original, RefreshToken replacement) {
        assertTrue(original.isRotated());
        assertEquals(replacement.getId(), original.getReplacedByToken().getId());
        assertEquals(original.getFamilyId(), replacement.getFamilyId());
    }

    private void assertRevokedFamily(RefreshToken token) {
        RefreshTokenFamily family = findFamily(token);
        assertTrue(token.isRevoked());
        assertTrue(family.isRevoked());
        assertTrue(tokenRepository.findAllByFamily_IdAndRevokedAtIsNull(family.getId()).isEmpty());
    }

    private void assertBusinessTableCounts(long users, long wallets, long tokens, long families) {
        assertEquals(users, userRepository.count(), "User count");
        assertEquals(wallets, walletRepository.count(), "Wallet count");
        assertEquals(tokens, tokenRepository.count(), "Refresh token count");
        assertEquals(families, familyRepository.count(), "Family count");
    }

    private record OrderedResult<A, B>(A first, B second, int blockedPid) {}

    private record LockedFamily(int pid, UUID familyId, Instant revokedAt) {}
}
