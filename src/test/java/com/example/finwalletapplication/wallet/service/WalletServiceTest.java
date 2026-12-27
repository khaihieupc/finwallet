package com.example.finwalletapplication.wallet.service;

import com.example.finwalletapplication.common.exception.UserLockedException;
import com.example.finwalletapplication.common.exception.UserNotAuthenticatedException;
import com.example.finwalletapplication.common.exception.WalletNotFoundException;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.service.UserService;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletServiceTest {
    @Mock
    private WalletRepository walletRepository;

    @Mock
    private UserService userService;

    @InjectMocks
    private WalletService walletService;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void getCurrentWalletReturnsWalletRegardlessOfLockStatus(boolean locked) {
        UUID userId = UUID.randomUUID();
        User user = new User("user@example.com", "0912345678");
        ReflectionTestUtils.setField(user, "id", userId);
        Wallet wallet = new Wallet(user);
        if (locked) {
            wallet.lock();
        }
        when(userService.getCurrentUser(userId)).thenReturn(user);
        when(walletRepository.findByUser_Id(userId)).thenReturn(Optional.of(wallet));

        assertSame(wallet, walletService.getCurrentWallet(userId));

        verifyWalletLookupOrder(userId);
    }

    @Test
    void getCurrentWalletFailsWhenWalletNotFound() {
        UUID userId = UUID.randomUUID();
        User user = new User("user@example.com", "0912345678");
        ReflectionTestUtils.setField(user, "id", userId);
        when(userService.getCurrentUser(userId)).thenReturn(user);
        when(walletRepository.findByUser_Id(userId)).thenReturn(Optional.empty());

        WalletNotFoundException exception = assertThrows(WalletNotFoundException.class,
                () -> walletService.getCurrentWallet(userId));
        assertEquals("Wallet not found", exception.getMessage());

        verifyWalletLookupOrder(userId);
    }

    @Test
    void getCurrentWalletFailsWhenUserIdIsNull() {
        assertUnauthenticatedUserRejected(null, "User not authenticated");
    }

    @Test
    void getCurrentWalletFailsWhenUserNotFound() {
        assertUnauthenticatedUserRejected(UUID.randomUUID(), "User not authenticated.");
    }

    @Test
    void getCurrentWalletFailsWhenUserIsLocked() {
        UUID userId = UUID.randomUUID();
        UserLockedException failure = new UserLockedException("User is locked");
        when(userService.getCurrentUser(userId)).thenThrow(failure);

        UserLockedException exception = assertThrows(UserLockedException.class,
                () -> walletService.getCurrentWallet(userId));
        assertSame(failure, exception);
        assertEquals("User is locked", exception.getMessage());

        verify(userService).getCurrentUser(userId);
        verifyNoInteractions(walletRepository);
    }

    @Test
    void lockWalletSuccessfully() {
        assertWalletStatusChange(WalletStatus.ACTIVE, WalletStatus.LOCKED, walletService::lockWallet);
    }

    @Test
    void lockWalletWhenAlreadyLocked() {
        assertWalletStatusChange(WalletStatus.LOCKED, WalletStatus.LOCKED, walletService::lockWallet);
    }

    @Test
    void unlockWalletSuccessfully() {
        assertWalletStatusChange(WalletStatus.LOCKED, WalletStatus.ACTIVE, walletService::unlockWallet);
    }

    @Test
    void unlockWalletWhenAlreadyActive() {
        assertWalletStatusChange(WalletStatus.ACTIVE, WalletStatus.ACTIVE, walletService::unlockWallet);
    }

    private void assertWalletStatusChange(WalletStatus initialStatus, WalletStatus expectedStatus,
                                          BiFunction<UUID, UUID, Wallet> changeStatus) {
        UUID adminId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        User admin = new User("admin@example.com", "0912345678");
        ReflectionTestUtils.setField(admin, "id", adminId);
        ReflectionTestUtils.setField(admin, "role", UserRole.ADMIN);

        User owner = new User("owner@example.com", "0987654321");
        Wallet wallet = new Wallet(owner);
        ReflectionTestUtils.setField(wallet, "id", walletId);
        Long version = 3L;
        ReflectionTestUtils.setField(wallet, "version", version);
        BigDecimal balance = new BigDecimal("125000.00");
        wallet.credit(balance);
        String currency = wallet.getCurrency();
        if (initialStatus == WalletStatus.LOCKED) {
            wallet.lock();
        }
        when(userService.getCurrentUser(adminId)).thenReturn(admin);
        when(walletRepository.findById(walletId)).thenReturn(Optional.of(wallet));

        Wallet result = changeStatus.apply(adminId, walletId);

        assertSame(wallet, result);
        assertEquals(expectedStatus, result.getStatus());
        assertEquals(balance, result.getBalance());
        assertEquals(currency, result.getCurrency());
        assertEquals(version, result.getVersion());
        assertEquals(UserStatus.ACTIVE, owner.getStatus());
        assertSame(owner, result.getUser());

        InOrder inOrder = inOrder(userService, walletRepository);
        inOrder.verify(userService).getCurrentUser(adminId);
        inOrder.verify(walletRepository).findById(walletId);
        inOrder.verify(walletRepository).flush();
        verifyNoMoreInteractions(userService, walletRepository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenAdminIdIsNull(boolean lock) {
        assertAdminLookupFails(null, new UserNotAuthenticatedException("User not authenticated"), lock);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenAdminNotFound(boolean lock) {
        assertAdminLookupFails(UUID.randomUUID(),
                new UserNotAuthenticatedException("User not authenticated."), lock);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenAdminIsLocked(boolean lock) {
        assertAdminLookupFails(UUID.randomUUID(), new UserLockedException("User is locked"), lock);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenUserIsNotAdmin(boolean lock) {
        UUID userId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        User customer = new User("customer@example.com", "0987654321");
        ReflectionTestUtils.setField(customer, "id", userId);
        when(userService.getCurrentUser(userId)).thenReturn(customer);

        assertThrows(AccessDeniedException.class, () -> changeWalletStatus(lock, userId, walletId));

        verify(userService).getCurrentUser(userId);
        verifyNoInteractions(walletRepository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenWalletNotFound(boolean lock) {
        UUID adminId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        mockCurrentAdmin(adminId);
        when(walletRepository.findById(walletId)).thenReturn(Optional.empty());

        assertThrows(WalletNotFoundException.class, () -> changeWalletStatus(lock, adminId, walletId));

        InOrder order = inOrder(userService, walletRepository);
        order.verify(userService).getCurrentUser(adminId);
        order.verify(walletRepository).findById(walletId);
        verifyNoMoreInteractions(userService, walletRepository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenOptimisticLockConflict(boolean lock) {
        UUID adminId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        mockCurrentAdmin(adminId);
        Wallet wallet = new Wallet(new User("owner@example.com", "0987654321"));
        if (!lock) {
            wallet.lock();
        }
        when(walletRepository.findById(walletId)).thenReturn(Optional.of(wallet));
        OptimisticLockingFailureException failure = new OptimisticLockingFailureException("Concurrent wallet update");
        doThrow(failure).when(walletRepository).flush();

        assertSame(failure, assertThrows(OptimisticLockingFailureException.class,
                () -> changeWalletStatus(lock, adminId, walletId)));

        InOrder order = inOrder(userService, walletRepository);
        order.verify(userService).getCurrentUser(adminId);
        order.verify(walletRepository).findById(walletId);
        order.verify(walletRepository).flush();
        verifyNoMoreInteractions(userService, walletRepository);
    }

    private void assertAdminLookupFails(UUID adminId, RuntimeException failure,
                                        boolean lock) {
        UUID walletId = UUID.randomUUID();
        when(userService.getCurrentUser(adminId)).thenThrow(failure);

        assertSame(failure, assertThrows(failure.getClass(),
                () -> changeWalletStatus(lock, adminId, walletId)));

        verify(userService).getCurrentUser(adminId);
        verifyNoInteractions(walletRepository);
    }

    private Wallet changeWalletStatus(boolean lock, UUID adminId, UUID walletId) {
        return lock ? walletService.lockWallet(adminId, walletId) : walletService.unlockWallet(adminId, walletId);
    }

    private void mockCurrentAdmin(UUID adminId) {
        User admin = new User("admin@example.com", "0912345678");
        ReflectionTestUtils.setField(admin, "id", adminId);
        ReflectionTestUtils.setField(admin, "role", UserRole.ADMIN);
        when(userService.getCurrentUser(adminId)).thenReturn(admin);
    }

    private void verifyWalletLookupOrder(UUID userId) {
        InOrder inOrder = inOrder(userService, walletRepository);
        inOrder.verify(userService).getCurrentUser(userId);
        inOrder.verify(walletRepository).findByUser_Id(userId);
        inOrder.verifyNoMoreInteractions();
    }

    private void assertUnauthenticatedUserRejected(UUID userId, String expectedMessage) {
        UserNotAuthenticatedException failure = new UserNotAuthenticatedException(expectedMessage);
        when(userService.getCurrentUser(userId)).thenThrow(failure);

        UserNotAuthenticatedException exception = assertThrows(UserNotAuthenticatedException.class,
                () -> walletService.getCurrentWallet(userId));
        assertSame(failure, exception);
        assertEquals(expectedMessage, exception.getMessage());

        verify(userService).getCurrentUser(userId);
        verifyNoInteractions(walletRepository);
    }
}
