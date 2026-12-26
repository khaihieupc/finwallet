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
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletControllerTest {
    @Mock
    private WalletService walletService;

    @InjectMocks
    private WalletController walletController;

    @ParameterizedTest
    @EnumSource(WalletStatus.class)
    void getCurrentWalletReturnsSuccessResponse(WalletStatus status) {
        UUID userId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        BigDecimal balance = new BigDecimal("150000.00");
        Instant createdAt = Instant.parse("2026-12-01T08:00:00Z");
        Instant updatedAt = Instant.parse("2026-12-26T08:00:00Z");

        User user = new User("user@example.com", "0912345678");
        ReflectionTestUtils.setField(user, "id", userId);
        Wallet wallet = new Wallet(user);
        ReflectionTestUtils.setField(wallet, "id", walletId);
        ReflectionTestUtils.setField(wallet, "createdAt", createdAt);
        ReflectionTestUtils.setField(wallet, "updatedAt", updatedAt);
        wallet.credit(balance);
        if (status == WalletStatus.LOCKED) {
            wallet.lock();
        }
        when(walletService.getCurrentWallet(userId)).thenReturn(wallet);

        ApiResponse<WalletResponse> response = walletController.getCurrentWallet(userId);

        assertEquals(200, response.getStatus());
        assertEquals("Success", response.getMessage());
        WalletResponse data = response.getData();
        assertNotNull(data);
        assertEquals(walletId, data.getId());
        assertEquals(balance, data.getBalance());
        assertEquals("VND", data.getCurrency());
        assertEquals(status, data.getStatus());
        assertEquals(createdAt, data.getCreatedAt());
        assertEquals(updatedAt, data.getUpdatedAt());
        verify(walletService).getCurrentWallet(userId);
    }

    @Test
    void getCurrentWalletPropagatesWalletNotFoundException() {
        assertGetCurrentWalletPropagates(new WalletNotFoundException("Wallet not found"));
    }

    @Test
    void getCurrentWalletPropagatesUserNotAuthenticatedException() {
        assertGetCurrentWalletPropagates(new UserNotAuthenticatedException("User not authenticated"));
    }

    @Test
    void getCurrentWalletPropagatesUserLockedException() {
        assertGetCurrentWalletPropagates(new UserLockedException("User is locked"));
    }

    private void assertGetCurrentWalletPropagates(RuntimeException failure) {
        UUID userId = UUID.randomUUID();
        when(walletService.getCurrentWallet(userId)).thenThrow(failure);

        assertSame(failure, assertThrows(failure.getClass(), () -> walletController.getCurrentWallet(userId)));

        verify(walletService).getCurrentWallet(userId);
    }
}
