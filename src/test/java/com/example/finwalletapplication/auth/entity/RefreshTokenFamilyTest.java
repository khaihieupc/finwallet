package com.example.finwalletapplication.auth.entity;

import com.example.finwalletapplication.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class RefreshTokenFamilyTest {
    private final User user = new User("test@example.com", "0901234567");

    @Test
    void createFamilySuccessfully() {
        RefreshTokenFamily family = new RefreshTokenFamily(user);

        assertSame(user, family.getUser());
        assertNull(family.getRevokedAt());
        assertFalse(family.isRevoked());
    }

    @Test
    void createFamilyWhenUserIsNull() {
        NullPointerException exception = assertThrowsExactly(NullPointerException.class,
                () -> new RefreshTokenFamily(null));

        assertEquals("User must not be null", exception.getMessage());
    }

    @Test
    void isActiveWhenFamilyNotRevoked() {
        RefreshTokenFamily family = new RefreshTokenFamily(user);

        assertTrue(family.isActive());
    }

    @Test
    void isActiveWhenFamilyRevoked() {
        RefreshTokenFamily family = new RefreshTokenFamily(user);
        family.revoke();

        assertFalse(family.isActive());
    }

    @Test
    void isRevokedWhenFamilyNotRevoked() {
        RefreshTokenFamily family = new RefreshTokenFamily(user);

        assertFalse(family.isRevoked());
    }

    @Test
    void isRevokedWhenFamilyRevoked() {
        RefreshTokenFamily family = new RefreshTokenFamily(user);
        family.revoke();

        assertTrue(family.isRevoked());
    }

    @Test
    void revokeSuccessfully() {
        RefreshTokenFamily family = new RefreshTokenFamily(user);

        family.revoke();

        assertNotNull(family.getRevokedAt());
        assertTrue(family.isRevoked());
        assertFalse(family.isActive());
    }

    @Test
    void revokeWhenAlreadyRevoked() {
        RefreshTokenFamily family = new RefreshTokenFamily(user);
        Instant originalRevokedAt = Instant.now().minusSeconds(60);
        ReflectionTestUtils.setField(family, "revokedAt", originalRevokedAt);

        family.revoke();

        assertEquals(originalRevokedAt, family.getRevokedAt());
    }
}
