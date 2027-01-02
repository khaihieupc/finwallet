package com.example.finwalletapplication.integration.repository;

import com.example.finwalletapplication.integration.AbstractIntegrationTest;
import com.example.finwalletapplication.transaction.entity.Transaction;
import com.example.finwalletapplication.transaction.enums.TransactionType;
import com.example.finwalletapplication.transaction.repository.TransactionRepository;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TransactionRepositoryIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private WalletRepository walletRepository;
    @Autowired
    private TransactionRepository transactionRepository;

    @Test
    void shouldSaveAndRetrieveTransaction() {
        User owner = userRepository.saveAndFlush(new User("owner@example.com", "0912345678"));
        BigDecimal amount = new BigDecimal("100000.00");
        BigDecimal balanceBefore = new BigDecimal("0.00");
        String idempotencyKey = "repository-deposit";
        Wallet wallet = new Wallet(owner);
        wallet.credit(amount);
        walletRepository.saveAndFlush(wallet);

        Transaction saved = transactionRepository.saveAndFlush(new Transaction(
                wallet, TransactionType.DEPOSIT, amount, balanceBefore, wallet.getBalance(), idempotencyKey));

        assertNotNull(saved.getId());
        Transaction reloaded = transactionRepository.findById(saved.getId()).orElseThrow();
        assertEquals(saved.getId(), reloaded.getId());
        assertEquals(wallet.getId(), reloaded.getWallet().getId());
        assertEquals(TransactionType.DEPOSIT, reloaded.getType());
        assertEquals(amount, reloaded.getAmount());
        assertEquals("VND", reloaded.getCurrency());
        assertEquals(balanceBefore, reloaded.getBalanceBefore());
        assertEquals(amount, reloaded.getBalanceAfter());
        assertEquals(idempotencyKey, reloaded.getIdempotencyKey());
        assertNotNull(reloaded.getCreatedAt());
    }

    @Test
    void shouldFindByWalletIdAndIdempotencyKey() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        Wallet other = createWallet("other@example.com", "0987654321");
        Transaction expected = createDeposit(wallet.getId(), "shared");
        createDeposit(wallet.getId(), "different");
        createDeposit(other.getId(), "shared");

        assertEquals(expected.getId(), transactionRepository
                .findByWallet_IdAndIdempotencyKey(wallet.getId(), "shared").orElseThrow().getId());
    }

    @Test
    void shouldReturnEmptyWhenIdempotencyKeyNotFound() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        Wallet other = createWallet("other@example.com", "0987654321");
        createDeposit(wallet.getId(), "existing");
        createDeposit(other.getId(), "missing");

        assertTrue(transactionRepository.findByWallet_IdAndIdempotencyKey(wallet.getId(), "missing").isEmpty());
    }

    @Test
    void shouldFindTransactionsByWalletId() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        Wallet other = createWallet("other@example.com", "0987654321");
        Transaction first = createDeposit(wallet.getId(), "first");
        Transaction second = createDeposit(wallet.getId(), "second");
        createDeposit(other.getId(), "other");

        var page = transactionRepository.findByWallet_IdOrderByCreatedAtDescIdDesc(PageRequest.of(0, 10), wallet.getId());

        assertEquals(2L, page.getTotalElements());
        assertEquals(Set.of(first.getId(), second.getId()), Set.copyOf(page.map(Transaction::getId).getContent()));
    }

    @Test
    void shouldPaginateTransactions() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        Transaction first = createDeposit(wallet.getId(), "first");
        Transaction second = createDeposit(wallet.getId(), "second");
        Transaction third = createDeposit(wallet.getId(), "third");

        var firstPage = transactionRepository
                .findByWallet_IdOrderByCreatedAtDescIdDesc(PageRequest.of(0, 2), wallet.getId());
        var secondPage = transactionRepository
                .findByWallet_IdOrderByCreatedAtDescIdDesc(PageRequest.of(1, 2), wallet.getId());

        assertEquals(3L, firstPage.getTotalElements());
        assertEquals(3L, secondPage.getTotalElements());
        assertEquals(2, firstPage.getTotalPages());
        assertEquals(2, firstPage.getNumberOfElements());
        assertEquals(1, secondPage.getNumberOfElements());
        assertTrue(firstPage.hasNext());
        assertTrue(secondPage.isLast());
        assertEquals(Set.of(first.getId(), second.getId(), third.getId()), Set.of(
                firstPage.getContent().get(0).getId(),
                firstPage.getContent().get(1).getId(),
                secondPage.getContent().getFirst().getId()));
    }

    @Test
    void shouldOrderTransactionsByCreatedAtAndIdDesc() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        UUID lowerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID higherId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID olderId = UUID.fromString("00000000-0000-0000-0000-000000000003");
        jdbcTemplate.update("""
                INSERT INTO public.transactions (
                    id, wallet_id, type, amount, currency, balance_before, balance_after, idempotency_key, created_at
                )
                VALUES
                    (?, ?, 'DEPOSIT', 100, 'VND', 100, 200, 'lower', TIMESTAMPTZ '2026-12-02 00:00:00+00'),
                    (?, ?, 'DEPOSIT', 100, 'VND', 200, 300, 'higher', TIMESTAMPTZ '2026-12-02 00:00:00+00'),
                    (?, ?, 'DEPOSIT', 100, 'VND', 0, 100, 'older', TIMESTAMPTZ '2026-12-01 00:00:00+00')
                """, lowerId, wallet.getId(), higherId, wallet.getId(), olderId, wallet.getId());

        var page = transactionRepository
                .findByWallet_IdOrderByCreatedAtDescIdDesc(PageRequest.of(0, 10), wallet.getId());

        assertEquals(List.of(higherId, lowerId, olderId), page.map(Transaction::getId).getContent());
    }

    @Test
    void shouldFindByIdAndWalletId() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        Transaction expected = createDeposit(wallet.getId(), "expected");
        createDeposit(wallet.getId(), "different");

        assertEquals(expected.getId(), transactionRepository
                .findByIdAndWallet_Id(expected.getId(), wallet.getId()).orElseThrow().getId());
    }

    @Test
    void shouldNotFindTransactionOfAnotherWallet() {
        Wallet wallet = createWallet("owner@example.com", "0912345678");
        Wallet other = createWallet("other@example.com", "0987654321");
        Transaction otherTransaction = createDeposit(other.getId(), "other");
        createDeposit(wallet.getId(), "own");

        assertTrue(transactionRepository.findByIdAndWallet_Id(otherTransaction.getId(), wallet.getId()).isEmpty());
    }

    private Wallet createWallet(String email, String phoneNumber) {
        User owner = userRepository.saveAndFlush(new User(email, phoneNumber));
        return walletRepository.saveAndFlush(new Wallet(owner));
    }

    private Transaction createDeposit(UUID walletId, String idempotencyKey) {
        Wallet wallet = walletRepository.findById(walletId).orElseThrow();
        BigDecimal amount = new BigDecimal("100.00");
        BigDecimal balanceBefore = wallet.getBalance();
        wallet.credit(amount);
        Wallet savedWallet = walletRepository.saveAndFlush(wallet);
        return transactionRepository.saveAndFlush(new Transaction(
                savedWallet, TransactionType.DEPOSIT, amount, balanceBefore, savedWallet.getBalance(), idempotencyKey));
    }
}
