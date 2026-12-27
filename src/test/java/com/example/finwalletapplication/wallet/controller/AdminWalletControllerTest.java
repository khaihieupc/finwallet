package com.example.finwalletapplication.wallet.controller;

import com.example.finwalletapplication.common.exception.UserLockedException;
import com.example.finwalletapplication.common.exception.UserNotAuthenticatedException;
import com.example.finwalletapplication.common.exception.WalletNotFoundException;
import com.example.finwalletapplication.common.response.ApiResponse;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.wallet.dto.WalletResponse;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import com.example.finwalletapplication.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminWalletControllerTest {

    @Mock
    private WalletService walletService;

    @InjectMocks
    private AdminWalletController adminWalletController;

    @Test
    void lockWalletSuccessfully() {
        assertWalletActionSuccessfully(true, WalletStatus.LOCKED, "Wallet locked successfully");
    }

    @Test
    void unlockWalletSuccessfully() {
        assertWalletActionSuccessfully(false, WalletStatus.ACTIVE, "Wallet unlocked successfully");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenAdminNotAuthenticated(boolean lock) {
        assertWalletActionFails(lock, null,
                new UserNotAuthenticatedException("User not authenticated"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenAdminIsLocked(boolean lock) {
        assertWalletActionFails(lock, UUID.randomUUID(),
                new UserLockedException("User is locked"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenAccessDenied(boolean lock) {
        assertWalletActionFails(lock, UUID.randomUUID(),
                new AccessDeniedException("Access denied"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenWalletNotFound(boolean lock) {
        assertWalletActionFails(lock, UUID.randomUUID(),
                new WalletNotFoundException("Wallet not found"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failsWhenOptimisticLockConflict(boolean lock) {
        assertWalletActionFails(lock, UUID.randomUUID(),
                new OptimisticLockingFailureException("Concurrent wallet update"));
    }

    private void assertWalletActionSuccessfully(boolean lock, WalletStatus expectedStatus, String expectedMessage) {
        UUID adminId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        Wallet wallet = new Wallet(new User("owner@example.com", "0987654321"));
        ReflectionTestUtils.setField(wallet, "id", walletId);
        ReflectionTestUtils.setField(wallet, "createdAt", Instant.parse("2026-12-01T08:00:00Z"));
        ReflectionTestUtils.setField(wallet, "updatedAt", Instant.parse("2026-12-27T04:00:00Z"));
        wallet.credit(new BigDecimal("125000.00"));

        ApiResponse<WalletResponse> response;
        if (lock) {
            wallet.lock();
            when(walletService.lockWallet(adminId, walletId)).thenReturn(wallet);
            response = adminWalletController.lockWallet(adminId, walletId);
            verify(walletService).lockWallet(adminId, walletId);
        } else {
            when(walletService.unlockWallet(adminId, walletId)).thenReturn(wallet);
            response = adminWalletController.unlockWallet(adminId, walletId);
            verify(walletService).unlockWallet(adminId, walletId);
        }

        assertWalletResponse(response, wallet, expectedMessage, expectedStatus);
        verifyNoMoreInteractions(walletService);
    }

    private void assertWalletResponse(ApiResponse<WalletResponse> response, Wallet wallet,
                                      String expectedMessage, WalletStatus expectedStatus) {
        assertEquals(200, response.getStatus());
        assertEquals(expectedMessage, response.getMessage());

        WalletResponse data = response.getData();
        assertNotNull(data);
        assertEquals(wallet.getId(), data.getId());
        assertEquals(wallet.getBalance(), data.getBalance());
        assertEquals(wallet.getCurrency(), data.getCurrency());
        assertEquals(expectedStatus, data.getStatus());
        assertEquals(wallet.getCreatedAt(), data.getCreatedAt());
        assertEquals(wallet.getUpdatedAt(), data.getUpdatedAt());
    }

    private void assertWalletActionFails(boolean lock, UUID adminId, RuntimeException failure) {
        UUID walletId = UUID.randomUUID();
        if (lock) {
            when(walletService.lockWallet(adminId, walletId)).thenThrow(failure);

            assertSame(failure, assertThrows(failure.getClass(),
                    () -> adminWalletController.lockWallet(adminId, walletId)));

            verify(walletService).lockWallet(adminId, walletId);
        } else {
            when(walletService.unlockWallet(adminId, walletId)).thenThrow(failure);

            assertSame(failure, assertThrows(failure.getClass(),
                    () -> adminWalletController.unlockWallet(adminId, walletId)));

            verify(walletService).unlockWallet(adminId, walletId);
        }
        verifyNoMoreInteractions(walletService);
    }
}
