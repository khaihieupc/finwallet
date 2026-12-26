package com.example.finwalletapplication.user.controller;

import com.example.finwalletapplication.common.exception.UserLockedException;
import com.example.finwalletapplication.common.exception.UserNotAuthenticatedException;
import com.example.finwalletapplication.common.response.ApiResponse;
import com.example.finwalletapplication.user.dto.CurrentUserResponse;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserControllerTest {

    @Mock
    private UserService userService;

    @InjectMocks
    private UserController userController;

    @ParameterizedTest
    @EnumSource(value = UserRole.class, names = {"CUSTOMER", "ADMIN"})
    void getCurrentUserReturnsSuccessResponse(UserRole role) {
        UUID userId = UUID.randomUUID();
        User user = new User("user@example.com", "0912345678");
        ReflectionTestUtils.setField(user, "id", userId);
        ReflectionTestUtils.setField(user, "role", role);
        ReflectionTestUtils.setField(user, "createdAt", Instant.parse("2026-01-01T00:00:00Z"));
        when(userService.getCurrentUser(userId)).thenReturn(user);

        ApiResponse<CurrentUserResponse> response = userController.getCurrentUser(userId);

        assertEquals(200, response.getStatus());
        assertEquals("Success", response.getMessage());
        CurrentUserResponse data = response.getData();
        assertNotNull(data);
        assertEquals(user.getId(), data.getId());
        assertEquals(user.getEmail(), data.getEmail());
        assertEquals(user.getPhoneNumber(), data.getPhoneNumber());
        assertEquals(user.getRole(), data.getRole());
        assertEquals(user.getStatus(), data.getStatus());
        assertEquals(user.getCreatedAt(), data.getCreatedAt());
        verify(userService).getCurrentUser(userId);
        verifyNoMoreInteractions(userService);
    }

    @Test
    void getCurrentUserPropagatesUserNotAuthenticatedException() {
        UUID userId = UUID.randomUUID();
        UserNotAuthenticatedException failure = new UserNotAuthenticatedException("User not authenticated");
        when(userService.getCurrentUser(userId)).thenThrow(failure);

        assertSame(failure, assertThrows(UserNotAuthenticatedException.class,
                () -> userController.getCurrentUser(userId)));
        verify(userService).getCurrentUser(userId);
        verifyNoMoreInteractions(userService);
    }

    @Test
    void getCurrentUserPropagatesUserLockedException() {
        UUID userId = UUID.randomUUID();
        UserLockedException failure = new UserLockedException("User is locked");
        when(userService.getCurrentUser(userId)).thenThrow(failure);

        assertSame(failure, assertThrows(UserLockedException.class,
                () -> userController.getCurrentUser(userId)));
        verify(userService).getCurrentUser(userId);
        verifyNoMoreInteractions(userService);
    }
}
