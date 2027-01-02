package com.example.finwalletapplication.wallet.entity;

import com.example.finwalletapplication.common.exception.BalanceLimitExceededException;
import com.example.finwalletapplication.common.exception.InsufficientBalanceException;
import com.example.finwalletapplication.common.exception.WalletLockedException;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class WalletTest {
    private User user;
    private Wallet wallet;

    @BeforeEach
    void setUp() {
        user = mock(User.class);
        wallet = new Wallet(user);
    }

    @Test
    void createsWalletWithDefaultValues() {
        assertSame(user, wallet.getUser());
        assertEquals(new BigDecimal("0.00"), wallet.getBalance());
        assertEquals(WalletStatus.ACTIVE, wallet.getStatus());
        assertEquals("VND", wallet.getCurrency());
        assertNull(wallet.getVersion());
    }

    @Test
    void throwsExceptionWhenUserIsNull() {
        assertThrows(NullPointerException.class, () -> new Wallet(null));
    }

    @Test
    void isActiveWhenWalletIsCreated() {
        assertTrue(wallet.isActive());
    }

    @Test
    void isNotLockedWhenWalletIsCreated() {
        assertFalse(wallet.isLocked());
    }

    @Test
    void locksWalletSuccessfully() {
        wallet.lock();

        assertEquals(WalletStatus.LOCKED, wallet.getStatus());
        assertTrue(wallet.isLocked());
        assertFalse(wallet.isActive());
    }

    @Test
    void unlocksWalletSuccessfully() {
        wallet.lock();
        wallet.unlock();

        assertEquals(WalletStatus.ACTIVE, wallet.getStatus());
        assertTrue(wallet.isActive());
        assertFalse(wallet.isLocked());
    }

    @Test
    void locksWalletWhenAlreadyLocked() {
        wallet.lock();
        wallet.lock();

        assertEquals(WalletStatus.LOCKED, wallet.getStatus());
    }

    @Test
    void unlocksWalletWhenAlreadyActive() {
        wallet.unlock();

        assertEquals(WalletStatus.ACTIVE, wallet.getStatus());
    }

    @Test
    void doesNotChangeBalanceWhenLocking() {
        wallet.credit(new BigDecimal("125.00"));
        BigDecimal originalBalance = wallet.getBalance();

        wallet.lock();

        assertEquals(originalBalance, wallet.getBalance());
    }

    @Test
    void doesNotChangeBalanceWhenUnlocking() {
        wallet.credit(new BigDecimal("125.00"));
        wallet.lock();
        BigDecimal originalBalance = wallet.getBalance();

        wallet.unlock();

        assertEquals(originalBalance, wallet.getBalance());
    }

    @Test
    void doesNotChangeVersionWhenChangingStatus() {
        Long originalVersion = 5L;
        ReflectionTestUtils.setField(wallet, "version", originalVersion);

        wallet.lock();
        assertEquals(originalVersion, wallet.getVersion());

        wallet.unlock();
        assertEquals(originalVersion, wallet.getVersion());
    }

    @Test
    void shouldCreditSuccessfully() {
        wallet.credit(new BigDecimal("100.00"));
        wallet.credit(new BigDecimal("25.00"));

        assertEquals(new BigDecimal("125.00"), wallet.getBalance());
    }

    @Test
    void shouldDebitSuccessfully() {
        wallet.credit(new BigDecimal("100.00"));
        wallet.debit(new BigDecimal("25.00"));

        assertEquals(new BigDecimal("75.00"), wallet.getBalance());
    }

    @Test
    void shouldDebitEntireBalance() {
        wallet.credit(new BigDecimal("100.00"));
        wallet.debit(new BigDecimal("100.00"));

        assertEquals(new BigDecimal("0.00"), wallet.getBalance());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "0.50", "100000000000000000"})
    void shouldRejectInvalidCreditAmount(String invalidAmount) {
        BigDecimal originalBalance = new BigDecimal("100.00");
        wallet.credit(originalBalance);
        BigDecimal amount = invalidAmount == null ? null : new BigDecimal(invalidAmount);

        assertThrows(IllegalArgumentException.class, () -> wallet.credit(amount));
        assertEquals(originalBalance, wallet.getBalance());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "0.50", "100000000000000000"})
    void shouldRejectInvalidDebitAmount(String invalidAmount) {
        BigDecimal originalBalance = new BigDecimal("100.00");
        wallet.credit(originalBalance);
        BigDecimal amount = invalidAmount == null ? null : new BigDecimal(invalidAmount);

        assertThrows(IllegalArgumentException.class, () -> wallet.debit(amount));
        assertEquals(originalBalance, wallet.getBalance());
    }

    @Test
    void shouldRejectCreditWhenWalletLocked() {
        BigDecimal originalBalance = new BigDecimal("100.00");
        wallet.credit(originalBalance);
        wallet.lock();

        assertThrows(WalletLockedException.class, () -> wallet.credit(BigDecimal.ONE));
        assertEquals(originalBalance, wallet.getBalance());
    }

    @Test
    void shouldRejectDebitWhenWalletLocked() {
        BigDecimal originalBalance = new BigDecimal("100.00");
        wallet.credit(originalBalance);
        wallet.lock();

        assertThrows(WalletLockedException.class, () -> wallet.debit(BigDecimal.ONE));
        assertEquals(originalBalance, wallet.getBalance());
    }

    @Test
    void shouldRejectInsufficientBalance() {
        BigDecimal originalBalance = new BigDecimal("100.00");
        wallet.credit(originalBalance);

        assertThrows(InsufficientBalanceException.class, () -> wallet.debit(new BigDecimal("101.00")));
        assertEquals(originalBalance, wallet.getBalance());
    }

    @Test
    void shouldAllowMaximumBalance() {
        BigDecimal maximumBalance = new BigDecimal("99999999999999999.00");
        wallet.credit(new BigDecimal("99999999999999998.00"));
        wallet.credit(BigDecimal.ONE);

        assertEquals(maximumBalance, wallet.getBalance());
    }

    @Test
    void shouldRejectBalanceOverflow() {
        BigDecimal originalBalance = new BigDecimal("99999999999999999.00");
        wallet.credit(originalBalance);

        assertThrows(BalanceLimitExceededException.class, () -> wallet.credit(BigDecimal.ONE));
        assertEquals(originalBalance, wallet.getBalance());
    }

    @Test
    void shouldAcceptAmountWithTrailingZeros() {
        wallet.credit(new BigDecimal("150.0000"));
        assertEquals(new BigDecimal("150.00"), wallet.getBalance());

        wallet.debit(new BigDecimal("50.0000"));
        assertEquals(new BigDecimal("100.00"), wallet.getBalance());
    }

    @Test
    void shouldAllowTransactionsAfterUnlock() {
        wallet.lock();
        wallet.unlock();

        wallet.credit(new BigDecimal("100.00"));
        wallet.debit(new BigDecimal("25.00"));

        assertEquals(new BigDecimal("75.00"), wallet.getBalance());
    }
}
