package com.example.finwalletapplication.integration.repository;

import com.example.finwalletapplication.integration.AbstractIntegrationTest;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class WalletRepositoryIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Test
    void shouldSaveWallet() {
        User owner = createUser("owner@example.com", "0912345678");
        Wallet wallet = new Wallet(owner);
        BigDecimal balance = new BigDecimal("125000.00");
        wallet.credit(balance);

        Wallet saved = walletRepository.saveAndFlush(wallet);

        assertNotNull(saved.getId());
        Wallet reloaded = walletRepository.findById(saved.getId()).orElseThrow();
        assertEquals(owner.getId(), reloaded.getUser().getId());
        assertEquals(balance, reloaded.getBalance());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
    }

    @Test
    void shouldPersistDefaultWalletValues() {
        Wallet saved = createWallet(createUser("owner@example.com", "0912345678"));

        Wallet reloaded = walletRepository.findById(saved.getId()).orElseThrow();

        assertEquals(new BigDecimal("0.00"), reloaded.getBalance());
        assertEquals("VND", reloaded.getCurrency());
        assertEquals(WalletStatus.ACTIVE, reloaded.getStatus());
        assertEquals(0L, reloaded.getVersion());
    }

    @Test
    void shouldFindWalletByUserId() {
        User owner = createUser("owner@example.com", "0912345678");
        Wallet saved = createWallet(owner);
        User anotherUser = createUser("other@example.com", "0987654321");
        createWallet(anotherUser);

        Wallet found = walletRepository.findByUser_Id(owner.getId()).orElseThrow();

        assertEquals(saved.getId(), found.getId());
    }

    @Test
    void shouldReturnEmptyWhenWalletNotFound() {
        User owner = createUser("owner@example.com", "0912345678");

        assertTrue(walletRepository.findByUser_Id(owner.getId()).isEmpty());
    }

    @Test
    void shouldCheckWalletExistsByUserId() {
        User owner = createUser("owner@example.com", "0912345678");
        User userWithoutWallet = createUser("other@example.com", "0987654321");
        createWallet(owner);

        assertTrue(walletRepository.existsByUser_Id(owner.getId()));
        assertFalse(walletRepository.existsByUser_Id(userWithoutWallet.getId()));
    }

    @Test
    void shouldFindWalletByIdAndUserId() {
        User owner = createUser("owner@example.com", "0912345678");
        Wallet saved = createWallet(owner);

        Wallet found = walletRepository.findByIdAndUser_Id(saved.getId(), owner.getId()).orElseThrow();

        assertEquals(saved.getId(), found.getId());
    }

    @Test
    void shouldReturnEmptyWhenWalletBelongsToAnotherUser() {
        Wallet saved = createWallet(createUser("owner@example.com", "0912345678"));
        User anotherUser = createUser("other@example.com", "0987654321");

        assertTrue(walletRepository.findByIdAndUser_Id(saved.getId(), anotherUser.getId()).isEmpty());
    }

    @Test
    void shouldRejectDuplicateWalletForSameUser() {
        User owner = createUser("owner@example.com", "0912345678");
        createWallet(owner);

        assertConstraintViolation("23505", () -> jdbcTemplate.update(
                "INSERT INTO public.wallets (user_id) VALUES (?)", owner.getId()));
        assertEquals(1L, walletRepository.count());
    }

    @Test
    void shouldRejectWalletForNonExistingUser() {
        assertConstraintViolation("23503", () -> jdbcTemplate.update(
                "INSERT INTO public.wallets (user_id) VALUES (?)", UUID.randomUUID()));
        assertEquals(0L, walletRepository.count());
    }

    @Test
    void shouldRejectNegativeBalance() {
        Wallet wallet = createWallet(createUser("owner@example.com", "0912345678"));

        assertConstraintViolation("23514", () -> jdbcTemplate.update(
                "UPDATE public.wallets SET balance = ? WHERE id = ?", new BigDecimal("-1000.00"), wallet.getId()));

        Wallet reloaded = walletRepository.findById(wallet.getId()).orElseThrow();
        assertEquals(new BigDecimal("0.00"), reloaded.getBalance());
    }

    @Test
    void shouldRejectInvalidWalletStatus() {
        Wallet wallet = createWallet(createUser("owner@example.com", "0912345678"));

        assertConstraintViolation("23514", () -> jdbcTemplate.update(
                "UPDATE public.wallets SET status = ? WHERE id = ?", "INVALID", wallet.getId()));

        Wallet reloaded = walletRepository.findById(wallet.getId()).orElseThrow();
        assertEquals(WalletStatus.ACTIVE, reloaded.getStatus());
    }

    @Test
    void shouldRejectInvalidCurrency() {
        Wallet wallet = createWallet(createUser("owner@example.com", "0912345678"));

        assertConstraintViolation("23514", () -> jdbcTemplate.update(
                "UPDATE public.wallets SET currency = ? WHERE id = ?", "USD", wallet.getId()));

        Wallet reloaded = walletRepository.findById(wallet.getId()).orElseThrow();
        assertEquals("VND", reloaded.getCurrency());
    }

    @Test
    void shouldRejectNegativeVersion() {
        Wallet wallet = createWallet(createUser("owner@example.com", "0912345678"));

        assertConstraintViolation("23514", () -> jdbcTemplate.update(
                "UPDATE public.wallets SET version = ? WHERE id = ?", -1L, wallet.getId()));

        Wallet reloaded = walletRepository.findById(wallet.getId()).orElseThrow();
        assertEquals(0L, reloaded.getVersion());
    }

    @Test
    void shouldIncrementVersionWhenWalletStatusChanges() {
        Wallet saved = createWallet(createUser("owner@example.com", "0912345678"));
        long initialVersion = saved.getVersion();

        saved.lock();
        walletRepository.saveAndFlush(saved);

        Wallet reloaded = walletRepository.findById(saved.getId()).orElseThrow();
        assertEquals(WalletStatus.LOCKED, reloaded.getStatus());
        assertEquals(initialVersion + 1, reloaded.getVersion());
    }

    @Test
    void shouldNotIncrementVersionWhenWalletStatusUnchanged() {
        Wallet saved = createWallet(createUser("owner@example.com", "0912345678"));
        long initialVersion = saved.getVersion();

        saved.unlock();
        walletRepository.saveAndFlush(saved);

        Wallet reloaded = walletRepository.findById(saved.getId()).orElseThrow();
        assertEquals(WalletStatus.ACTIVE, reloaded.getStatus());
        assertEquals(initialVersion, reloaded.getVersion());
    }

    private void assertConstraintViolation(String expectedSqlState, Runnable insert) {
        DataIntegrityViolationException failure = assertThrows(DataIntegrityViolationException.class, insert::run);
        SQLException cause = assertInstanceOf(SQLException.class, failure.getMostSpecificCause());
        assertEquals(expectedSqlState, cause.getSQLState());
    }

    private User createUser(String email, String phoneNumber) {
        return userRepository.saveAndFlush(new User(email, phoneNumber));
    }

    private Wallet createWallet(User user) {
        return walletRepository.saveAndFlush(new Wallet(user));
    }
}
