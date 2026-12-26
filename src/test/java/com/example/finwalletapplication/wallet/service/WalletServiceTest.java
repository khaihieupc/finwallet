package com.example.finwalletapplication.wallet.service;

import com.example.finwalletapplication.common.exception.UserLockedException;
import com.example.finwalletapplication.common.exception.UserNotAuthenticatedException;
import com.example.finwalletapplication.common.exception.WalletNotFoundException;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.service.UserService;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
