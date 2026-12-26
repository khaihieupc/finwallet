package com.example.finwalletapplication.user.service;

import com.example.finwalletapplication.common.exception.UserLockedException;
import com.example.finwalletapplication.common.exception.UserNotAuthenticatedException;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String PASSWORD = "TestPassword123!";

    @Mock
    private UserRepository userRepository;

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    @Test
    void registerSavesUserAndWalletAndReturnsSavedUser() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        User savedUser = new User(email, phoneNumber);
        String passwordHash = "encoded-password";
        when(passwordEncoder.encode(PASSWORD)).thenReturn(passwordHash);
        when(userRepository.existsByEmail(email)).thenReturn(false);
        when(userRepository.existsByPhoneNumber(phoneNumber)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenReturn(savedUser);

        User result = userService.register(email, phoneNumber, PASSWORD);

        verify(passwordEncoder).encode(PASSWORD);
        verify(userRepository, times(1)).existsByEmail(email);
        verify(userRepository, times(1)).existsByPhoneNumber(phoneNumber);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(1)).save(userCaptor.capture());
        assertEquals(email, userCaptor.getValue().getEmail());
        assertEquals(phoneNumber, userCaptor.getValue().getPhoneNumber());
        assertEquals(passwordHash, userCaptor.getValue().getPasswordHash());

        ArgumentCaptor<Wallet> walletCaptor = ArgumentCaptor.forClass(Wallet.class);
        verify(walletRepository, times(1)).save(walletCaptor.capture());
        assertSame(savedUser, walletCaptor.getValue().getUser());

        assertSame(savedUser, result);
    }

    @Test
    void registerThrowsExceptionWhenPasswordIsBlank() {
        assertThrows(IllegalArgumentException.class,
                () -> userService.register("user@example.com", "0912345678", "   "));

        verifyNoInteractions(passwordEncoder, userRepository, walletRepository);
    }

    @Test
    void registerThrowsExceptionWhenPasswordIsNull() {
        assertThrows(IllegalArgumentException.class,
                () -> userService.register("user@example.com", "0912345678", null));

        verifyNoInteractions(passwordEncoder, userRepository, walletRepository);
    }

    @Test
    void registerThrowsExceptionWhenEmailAlreadyExists() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        when(userRepository.existsByEmail(email)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> userService.register(email, phoneNumber, PASSWORD));

        verify(userRepository, never()).save(any(User.class));
        verify(walletRepository, never()).save(any(Wallet.class));
    }

    @Test
    void registerThrowsExceptionWhenPhoneNumberAlreadyExists() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        when(userRepository.existsByEmail(email)).thenReturn(false);
        when(userRepository.existsByPhoneNumber(phoneNumber)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> userService.register(email, phoneNumber, PASSWORD));

        verify(userRepository, never()).save(any(User.class));
        verify(walletRepository, never()).save(any(Wallet.class));
    }

    @Test
    void registerDoesNotCheckPhoneNumberWhenEmailAlreadyExists() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        when(userRepository.existsByEmail(email)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> userService.register(email, phoneNumber, PASSWORD));

        verify(userRepository, never()).existsByPhoneNumber(phoneNumber);
    }

    @Test
    void registerThrowsExceptionWhenSavingWalletFails() {
        String email = "user@example.com";
        String phoneNumber = "0912345678";
        User savedUser = new User(email, phoneNumber);
        RuntimeException walletSaveFailure = new RuntimeException("Wallet save failed");
        when(passwordEncoder.encode(PASSWORD)).thenReturn("encoded-password");
        when(userRepository.existsByEmail(email)).thenReturn(false);
        when(userRepository.existsByPhoneNumber(phoneNumber)).thenReturn(false);
        when(userRepository.save(any(User.class))).thenReturn(savedUser);
        when(walletRepository.save(any(Wallet.class))).thenThrow(walletSaveFailure);

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> userService.register(email, phoneNumber, PASSWORD));

        assertSame(walletSaveFailure, thrown);
    }

    @ParameterizedTest
    @EnumSource(value = UserRole.class, names = {"CUSTOMER", "ADMIN"})
    void getCurrentUserReturnsActiveUser(UserRole role) {
        UUID userId = UUID.randomUUID();
        User user = new User("user@example.com", "0912345678");
        ReflectionTestUtils.setField(user, "role", role);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertSame(user, userService.getCurrentUser(userId));

        verify(userRepository).findById(userId);
        verifyNoInteractions(walletRepository, passwordEncoder);
    }

    @Test
    void getCurrentUserRejectsNullUserId() {
        assertThrows(UserNotAuthenticatedException.class, () -> userService.getCurrentUser(null));

        verifyNoInteractions(userRepository, walletRepository, passwordEncoder);
    }

    @Test
    void getCurrentUserRejectsUnknownUserId() {
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThrows(UserNotAuthenticatedException.class, () -> userService.getCurrentUser(userId));

        verify(userRepository).findById(userId);
        verifyNoInteractions(walletRepository, passwordEncoder);
    }

    @ParameterizedTest
    @NullSource
    @EnumSource(value = UserStatus.class, names = "LOCKED")
    void getCurrentUserRejectsLockedOrNullStatus(UserStatus status) {
        UUID userId = UUID.randomUUID();
        User user = new User("user@example.com", "0912345678");
        ReflectionTestUtils.setField(user, "status", status);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThrows(UserLockedException.class, () -> userService.getCurrentUser(userId));

        verify(userRepository).findById(userId);
        verifyNoInteractions(walletRepository, passwordEncoder);
    }
}
