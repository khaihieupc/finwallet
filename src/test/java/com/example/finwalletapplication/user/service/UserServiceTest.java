package com.example.finwalletapplication.user.service;

import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private WalletRepository walletRepository;

    @InjectMocks
    private UserService userService;

    @Test
    void registerSavesUserAndWalletAndReturnsSavedUser() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        User savedUser = new User(email, phoneNumber);
        when(userRepository.existsByEmail(email)).thenReturn(false);
        when(userRepository.existsByPhoneNumber(phoneNumber)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenReturn(savedUser);

        User result = userService.register(email, phoneNumber);

        verify(userRepository, times(1)).existsByEmail(email);
        verify(userRepository, times(1)).existsByPhoneNumber(phoneNumber);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(1)).save(userCaptor.capture());
        assertEquals(email, userCaptor.getValue().getEmail());
        assertEquals(phoneNumber, userCaptor.getValue().getPhoneNumber());

        ArgumentCaptor<Wallet> walletCaptor = ArgumentCaptor.forClass(Wallet.class);
        verify(walletRepository, times(1)).save(walletCaptor.capture());
        assertSame(savedUser, walletCaptor.getValue().getUser());

        assertSame(savedUser, result);
    }

    @Test
    void registerThrowsExceptionWhenEmailAlreadyExists() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        when(userRepository.existsByEmail(email)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> userService.register(email, phoneNumber));

        verify(userRepository, never()).save(any(User.class));
        verify(walletRepository, never()).save(any(Wallet.class));
    }

    @Test
    void registerThrowsExceptionWhenPhoneNumberAlreadyExists() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        when(userRepository.existsByEmail(email)).thenReturn(false);
        when(userRepository.existsByPhoneNumber(phoneNumber)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> userService.register(email, phoneNumber));

        verify(userRepository, never()).save(any(User.class));
        verify(walletRepository, never()).save(any(Wallet.class));
    }

    @Test
    void registerDoesNotCheckPhoneNumberWhenEmailAlreadyExists() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        when(userRepository.existsByEmail(email)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> userService.register(email, phoneNumber));

        verify(userRepository, never()).existsByPhoneNumber(phoneNumber);
    }

    @Test
    void registerThrowsExceptionWhenSavingWalletFails() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        User savedUser = new User(email, phoneNumber);
        RuntimeException walletSaveFailure = new RuntimeException("Wallet save failed");
        when(userRepository.existsByEmail(email)).thenReturn(false);
        when(userRepository.existsByPhoneNumber(phoneNumber)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenReturn(savedUser);
        when(walletRepository.save(any(Wallet.class))).thenThrow(walletSaveFailure);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> userService.register(email, phoneNumber));

        assertSame(walletSaveFailure, thrown);
    }
}
