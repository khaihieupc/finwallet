package com.example.finwalletapplication.auth.entity;

import com.example.finwalletapplication.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RefreshTokenTest {
    private User user;
    private RefreshTokenFamily family;

    @BeforeEach
    void setUp() {
        user = createUser();
        family = createFamily(user);
    }

    private User createUser() {
        User owner = new User("test@gmail.com", "093243243");
        ReflectionTestUtils.setField(owner, "id", UUID.randomUUID());
        return owner;
    }

    private RefreshTokenFamily createFamily(User owner) {
        RefreshTokenFamily tokenFamily = new RefreshTokenFamily(owner);
        ReflectionTestUtils.setField(tokenFamily, "id", UUID.randomUUID());
        return tokenFamily;
    }

    private RefreshToken createActiveToken(String tokenHash) {
        return new RefreshToken(
                user,
                tokenHash,
                Instant.now().plusSeconds(3600),
                family
        );
    }

    private RefreshToken createActiveToken() {
        return createActiveToken("token-hash");
    }

    private RefreshToken createExpiredToken() {
        return new RefreshToken(
                user,
                "token-hash",
                Instant.now().minusSeconds(3600),
                family
        );
    }

    private void assertTokenRemainsActive(RefreshToken token) {
        assertTrue(token.isActive());
        assertNull(token.getRevokedAt());
        assertNull(token.getReplacedByToken());
    }

    @Test
    void constructorSuccessfully() {
        String tokenHash = "token-hash";
        Instant expiresAt = Instant.now().plusSeconds(3600);

        RefreshToken refreshToken = new RefreshToken(user, tokenHash, expiresAt, family);

        assertSame(user, refreshToken.getUser());
        assertEquals(tokenHash, refreshToken.getTokenHash());
        assertEquals(expiresAt, refreshToken.getExpiresAt());
        assertSame(family, refreshToken.getFamily());
        assertEquals(family.getId(), refreshToken.getFamilyId());
        assertNull(refreshToken.getId());
        assertNull(refreshToken.getRevokedAt());
        assertNull(refreshToken.getReplacedByToken());
    }

    @Test
    void constructorFailsWhenFamilyIsNull() {
        String tokenHash = "token-hash";
        Instant expiresAt = Instant.now().plusSeconds(3600);

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new RefreshToken(user, tokenHash, expiresAt, null));

        assertEquals("family must not be null", exception.getMessage());
    }

    @Test
    void constructorFailsWhenUserIsNull() {
        Instant expiresAt = Instant.now().plusSeconds(3600);

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new RefreshToken(null, "token-hash", expiresAt, family));

        assertEquals("user must not be null", exception.getMessage());
    }

    @Test
    void constructorFailsWhenTokenHashIsNull() {
        Instant expiresAt = Instant.now().plusSeconds(3600);

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new RefreshToken(user, null, expiresAt, family));

        assertEquals("tokenHash must not be null", exception.getMessage());
    }

    @Test
    void constructorFailsWhenExpiresAtIsNull() {
        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new RefreshToken(user, "token-hash", null, family));

        assertEquals("expiresAt must not be null", exception.getMessage());
    }

    @Test
    void constructorFailsWhenUserIdIsNull() {
        User unsavedUser = new User("test@gmail.com", "093243243");
        assertInvalidOwner(unsavedUser, family, "User ID must not be null");
    }

    @Test
    void constructorFailsWhenFamilyUserIdIsNull() {
        User unsavedOwner = new User("test@gmail.com", "093243243");
        assertInvalidOwner(user, createFamily(unsavedOwner), "User ID must not be null");
    }

    @Test
    void constructorFailsWhenBothUserIdsAreNull() {
        User unsavedUser = new User("test@gmail.com", "093243243");
        assertInvalidOwner(unsavedUser, createFamily(unsavedUser), "User ID must not be null");
    }

    @Test
    void constructorFailsWhenFamilyBelongsToAnotherUser() {
        assertInvalidOwner(user, createFamily(createUser()), "Token and family must belong to the same user");
    }

    private void assertInvalidOwner(User tokenUser, RefreshTokenFamily tokenFamily, String message) {
        Instant expiresAt = Instant.now().plusSeconds(3600);
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> new RefreshToken(tokenUser, "token-hash", expiresAt, tokenFamily));

        assertEquals(message, exception.getMessage());
    }

    @Test
    void constructorSucceedsWhenDifferentUserInstancesHaveSameId() {
        User sameUser = new User(user.getEmail(), user.getPhoneNumber());
        ReflectionTestUtils.setField(sameUser, "id", UUID.fromString(user.getId().toString()));

        RefreshToken token = new RefreshToken(sameUser, "token-hash", Instant.now().plusSeconds(3600), family);

        assertSame(sameUser, token.getUser());
        assertSame(family, token.getFamily());
    }

    @Test
    void isExpiredReturnsTrueWhenTokenExpired() {
        RefreshToken refreshToken = createExpiredToken();
        boolean isExpired = refreshToken.isExpired();
        assertTrue(isExpired);
    }

    @Test
    void isExpiredReturnsFalseWhenTokenNotExpired() {
        RefreshToken refreshToken = createActiveToken();
        boolean isExpired = refreshToken.isExpired();
        assertFalse(isExpired);
    }

    @Test
    void isRevokedReturnsTrueWhenTokenRevoked() {
        RefreshToken refreshToken = createActiveToken();
        refreshToken.revoke();
        assertTrue(refreshToken.isRevoked());
    }

    @Test
    void isRevokedReturnsFalseWhenTokenNotRevoked() {
        RefreshToken refreshToken = createActiveToken();
        assertFalse(refreshToken.isRevoked());
    }

    @Test
    void isActiveReturnsTrueWhenTokenValid() {
        RefreshToken refreshToken = createActiveToken();
        assertTrue(refreshToken.isActive());
    }

    @Test
    void isActiveReturnsFalseWhenTokenExpired() {
        RefreshToken refreshToken = createExpiredToken();
        assertFalse(refreshToken.isActive());
    }

    @Test
    void isActiveReturnsFalseWhenTokenRevoked() {
        RefreshToken refreshToken = createActiveToken();
        refreshToken.revoke();
        assertFalse(refreshToken.isActive());
    }

    @Test
    void revokeSuccessfully() {
        RefreshToken refreshToken = createActiveToken();
        refreshToken.revoke();
        assertNotNull(refreshToken.getRevokedAt());
        assertTrue(refreshToken.isRevoked());
        assertFalse(refreshToken.isActive());
    }

    @Test
    void revokeDoesNotChangeRevokedAtWhenAlreadyRevoked() {
        RefreshToken refreshToken = createActiveToken();
        Instant originalRevokedAt = Instant.parse("2025-01-01T00:00:00Z");
        ReflectionTestUtils.setField(refreshToken, "revokedAt", originalRevokedAt);

        refreshToken.revoke();

        assertEquals(originalRevokedAt, refreshToken.getRevokedAt());
    }

    @Test
    void isRotatedReturnsFalseWhenTokenIsActive() {
        // Arrange
        RefreshToken token = createActiveToken();

        // Act & Assert
        assertFalse(token.isRotated());
    }

    @Test
    void isRotatedReturnsFalseWhenTokenIsExpired() {
        RefreshToken token = createExpiredToken();

        assertFalse(token.isRotated());
    }

    @Test
    void isRotatedReturnsFalseWhenTokenIsOnlyRevoked() {
        RefreshToken token = createActiveToken();
        token.revoke();

        assertFalse(token.isRotated());
    }

    @Test
    void isRotatedReturnsTrueWhenTokenIsRotated() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = createActiveToken("new-token-hash");

        oldToken.rotate(newToken);

        assertTrue(oldToken.isRotated());
    }

    @Test
    void isRotatedReturnsTrueWhenRotatedTokenIsExpired() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = createActiveToken("new-token-hash");

        oldToken.rotate(newToken);
        ReflectionTestUtils.setField(oldToken, "expiresAt", Instant.now().minusSeconds(60));

        assertTrue(oldToken.isExpired());
        assertTrue(oldToken.isRotated());
    }

    @Test
    void rotateSuccessfully() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = createActiveToken("new-token-hash");
        oldToken.rotate(newToken);
        assertTrue(oldToken.isRevoked());
        assertFalse(oldToken.isActive());
        assertNotNull(oldToken.getRevokedAt());
        assertSame(newToken, oldToken.getReplacedByToken());
        assertTrue(newToken.isActive());

    }

    @Test
    void rotateSucceedsWhenSameFamilyInstanceHasNullId() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = createActiveToken("new-token-hash");
        ReflectionTestUtils.setField(family, "id", null);

        oldToken.rotate(newToken);

        assertTrue(oldToken.isRevoked());
        assertSame(newToken, oldToken.getReplacedByToken());
        assertTokenRemainsActive(newToken);
    }

    @Test
    void rotateFailsWhenDifferentFamilyInstancesHaveNullIds() {
        RefreshTokenFamily otherFamily = new RefreshTokenFamily(user);
        ReflectionTestUtils.setField(family, "id", null);
        assertNull(otherFamily.getId());
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = new RefreshToken(user, "new-token-hash",
                Instant.now().plusSeconds(3600), otherFamily);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> oldToken.rotate(newToken));

        assertEquals("New token must belong to the same family", exception.getMessage());
        assertTokenRemainsActive(oldToken);
        assertTokenRemainsActive(newToken);
    }

    @Test
    void rotateSucceedsWhenDifferentFamilyInstancesHaveSameId() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshTokenFamily sameFamily = new RefreshTokenFamily(user);
        ReflectionTestUtils.setField(sameFamily, "id", UUID.fromString(family.getId().toString()));
        RefreshToken newToken = new RefreshToken(user, "new-token-hash",
                Instant.now().plusSeconds(3600), sameFamily);

        oldToken.rotate(newToken);

        assertSame(newToken, oldToken.getReplacedByToken());
        assertTrue(oldToken.isRotated());
    }

    @Test
    void rotateFailsWhenNewTokenBelongsToAnotherFamily() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = new RefreshToken(user, "new-token-hash",
                Instant.now().plusSeconds(3600), createFamily(user));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> oldToken.rotate(newToken));

        assertEquals("New token must belong to the same family", exception.getMessage());
        assertTokenRemainsActive(oldToken);
        assertTokenRemainsActive(newToken);
    }

    @Test
    void rotateFailsWhenCurrentTokenExpired() {
        RefreshToken oldToken = createExpiredToken();
        RefreshToken newToken = createActiveToken("new-token-hash");
        assertThrows(IllegalStateException.class, () -> oldToken.rotate(newToken));
        assertTrue(oldToken.isExpired());
        assertFalse(oldToken.isRevoked());
        assertNull(oldToken.getRevokedAt());
        assertNull(oldToken.getReplacedByToken());
        assertTrue(newToken.isActive());
    }

    @Test
    void rotateFailsWhenCurrentTokenRevoked() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        oldToken.revoke();
        Instant originalRevokedAt = oldToken.getRevokedAt();
        RefreshToken newToken = createActiveToken("new-token-hash");
        assertThrows(IllegalStateException.class, () -> oldToken.rotate(newToken));
        assertTrue(oldToken.isRevoked());
        assertEquals(originalRevokedAt, oldToken.getRevokedAt());
        assertNull(oldToken.getReplacedByToken());
        assertTrue(newToken.isActive());
    }

    @Test
    void rotateFailsWhenNewTokenIsNull() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        assertThrows(IllegalArgumentException.class, () -> oldToken.rotate(null));
        assertTokenRemainsActive(oldToken);
    }

    @Test
    void rotateFailsWhenNewTokenIsSameObject() {
        RefreshToken oldToken = createActiveToken();

        assertThrows(IllegalArgumentException.class, () -> oldToken.rotate(oldToken));
        assertTokenRemainsActive(oldToken);
    }

    @Test
    void rotateFailsWhenNewTokenHasSameId() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = createActiveToken("new-token-hash");
        UUID tokenId = UUID.randomUUID();
        ReflectionTestUtils.setField(oldToken, "id", tokenId);
        ReflectionTestUtils.setField(newToken, "id", tokenId);

        assertThrows(IllegalArgumentException.class, () -> oldToken.rotate(newToken));
        assertTokenRemainsActive(oldToken);
    }

    @Test
    void rotateFailsWhenNewTokenHasSameHash() {
        RefreshToken oldToken = createActiveToken("same-token-hash");
        RefreshToken newToken = createActiveToken("same-token-hash");
        assertThrows(IllegalArgumentException.class, () -> oldToken.rotate(newToken));
        assertTokenRemainsActive(oldToken);

    }

    @Test
    void rotateFailsWhenNewTokenBelongsToAnotherUser() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        User anotherUser = new User("test2@gmail.com", "0987943432");
        ReflectionTestUtils.setField(anotherUser, "id", UUID.randomUUID());
        RefreshToken newToken = new RefreshToken(anotherUser, "new-token-hash",
                Instant.now().plusSeconds(3600), createFamily(anotherUser));
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> oldToken.rotate(newToken));
        assertEquals("New token must belong to the same user", exception.getMessage());
        assertTokenRemainsActive(oldToken);
    }

    @Test
    void rotateFailsWhenNewTokenExpired() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = createExpiredToken();
        assertThrows(IllegalArgumentException.class, () -> oldToken.rotate(newToken));
        assertTokenRemainsActive(oldToken);
    }

    @Test
    void rotateFailsWhenNewTokenRevoked() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = createActiveToken("new-token-hash");
        newToken.revoke();
        assertThrows(IllegalArgumentException.class, () -> oldToken.rotate(newToken));
        assertTokenRemainsActive(oldToken);
    }

    @Test
    void rotateFailsWhenUserIdIsNull() {
        User tokenUser = createUser();
        ReflectionTestUtils.setField(tokenUser, "id", user.getId());
        RefreshToken oldToken = new RefreshToken(tokenUser, "old-token-hash",
                Instant.now().plusSeconds(3600), family);
        RefreshToken newToken = createActiveToken("new-token-hash");
        ReflectionTestUtils.setField(tokenUser, "id", null);
        assertThrows(IllegalArgumentException.class, () -> oldToken.rotate(newToken));
        assertTokenRemainsActive(oldToken);
    }

    @Test
    void rotateFailsWhenBothUserIdsAreNull() {
        RefreshToken oldToken = createActiveToken("old-token-hash");
        RefreshToken newToken = createActiveToken("new-token-hash");
        ReflectionTestUtils.setField(user, "id", null);

        assertThrows(IllegalArgumentException.class, () -> oldToken.rotate(newToken));
        assertTokenRemainsActive(oldToken);
    }

}
