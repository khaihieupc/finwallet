package com.example.finwalletapplication.wallet.entity;

import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
        wallet.credit(new BigDecimal("125.50"));
        BigDecimal originalBalance = wallet.getBalance();

        wallet.lock();

        assertEquals(originalBalance, wallet.getBalance());
    }

    @Test
    void doesNotChangeBalanceWhenUnlocking() {
        wallet.credit(new BigDecimal("125.50"));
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
}
