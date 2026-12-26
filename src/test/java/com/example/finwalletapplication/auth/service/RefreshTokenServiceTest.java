package com.example.finwalletapplication.auth.service;

import com.example.finwalletapplication.auth.entity.RefreshToken;
import com.example.finwalletapplication.auth.entity.RefreshTokenFamily;
import com.example.finwalletapplication.auth.repository.RefreshTokenFamilyRepository;
import com.example.finwalletapplication.auth.repository.RefreshTokenRepository;
import com.example.finwalletapplication.common.config.JwtProperties;
import com.example.finwalletapplication.common.exception.InvalidRefreshTokenException;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private RefreshTokenFamilyRepository refreshTokenFamilyRepository;

    @Mock
    private JwtProperties jwtProperties;

    @InjectMocks
    private RefreshTokenService refreshTokenService;

    @Captor
    private ArgumentCaptor<RefreshToken> refreshTokenCaptor;

    @Captor
    private ArgumentCaptor<RefreshTokenFamily> refreshTokenFamilyCaptor;

    private UUID familyId;

    @BeforeEach
    void setUp() {
        familyId = UUID.randomUUID();
    }

    @Test
    void generateTokenReturnsNonNullToken() {
        String token = refreshTokenService.generateToken();

        assertNotNull(token);
    }

    @Test
    void generateTokenReturnsCorrectLength() {
        String token = refreshTokenService.generateToken();

        assertEquals(43, token.length());
    }

    @Test
    void generateTokenReturnsUrlSafeToken() {
        String token = refreshTokenService.generateToken();
        assertTrue(token.matches("[A-Za-z0-9_-]+"));

    }

    @Test
    void generateTokenReturnsDifferentTokens() {
        String firstToken = refreshTokenService.generateToken();
        String secondToken = refreshTokenService.generateToken();
        assertNotEquals(firstToken, secondToken);
    }

    @Test
    void hashTokenReturnsCorrectLength() {
        String hash = refreshTokenService.hashToken("refresh-token");

        assertEquals(64, hash.length());
    }

    @Test
    void hashTokenReturnsHexadecimalString() {
        String hash = refreshTokenService.hashToken("refresh-token");

        assertTrue(hash.matches("[a-f0-9]{64}"));
    }

    @Test
    void hashTokenReturnsSameHashForSameToken() {
        String token = "refresh-token";
        String firstHash = refreshTokenService.hashToken(token);
        String secondHash = refreshTokenService.hashToken(token);

        assertEquals(firstHash, secondHash);
    }

    @Test
    void hashTokenReturnsDifferentHashForDifferentTokens() {
        String firstHash = refreshTokenService.hashToken("refresh-token-1");
        String secondHash = refreshTokenService.hashToken("refresh-token-2");

        assertNotEquals(firstHash, secondHash);
    }

    @Test
    void hashTokenReturnsExpectedSha256Hash() {
        String hash = refreshTokenService.hashToken("abc");

        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash);
    }

    @Test
    void hashTokenThrowsExceptionWhenTokenIsNull() {
        assertThrows(IllegalArgumentException.class, () -> refreshTokenService.hashToken(null));
    }

    @Test
    void hashTokenThrowsExceptionWhenTokenIsBlank() {
        assertThrows(IllegalArgumentException.class, () -> refreshTokenService.hashToken(""));
        assertThrows(IllegalArgumentException.class, () -> refreshTokenService.hashToken("  \t\n"));
    }

    @Test
    void createRefreshTokenSuccessfully() {
        // Arrange
        User user = mockActiveUser();
        long expiration = Duration.ofDays(7).toMillis();
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(expiration);
        stubFamilySave();
        stubTokenSave();

        // Act
        Instant before = Instant.now();
        String rawToken = refreshTokenService.createRefreshToken(user);
        Instant after = Instant.now();

        // Assert
        assertNotNull(rawToken);
        assertTrue(rawToken.matches("[A-Za-z0-9_-]{43}"));
        InOrder inOrder = inOrder(refreshTokenFamilyRepository, refreshTokenRepository);
        inOrder.verify(refreshTokenFamilyRepository).save(refreshTokenFamilyCaptor.capture());
        inOrder.verify(refreshTokenRepository).save(refreshTokenCaptor.capture());

        RefreshTokenFamily savedFamily = refreshTokenFamilyCaptor.getValue();
        assertNotNull(savedFamily.getId());
        assertSame(user, savedFamily.getUser());
        assertTrue(savedFamily.isActive());
        assertNull(savedFamily.getRevokedAt());

        RefreshToken savedToken = refreshTokenCaptor.getValue();
        assertSame(user, savedToken.getUser());
        assertEquals(refreshTokenService.hashToken(rawToken), savedToken.getTokenHash());
        assertNotEquals(rawToken, savedToken.getTokenHash());
        assertFalse(savedToken.getExpiresAt().isBefore(before.plusMillis(expiration)));
        assertFalse(savedToken.getExpiresAt().isAfter(after.plusMillis(expiration)));
        assertTrue(savedToken.isActive());
        assertNull(savedToken.getRevokedAt());
        assertNull(savedToken.getReplacedByToken());
        assertSame(savedFamily, savedToken.getFamily());
        assertEquals(savedFamily.getId(), savedToken.getFamilyId());
    }

    @Test
    void createRefreshTokenCreatesDifferentFamilies() {
        // Arrange
        User user = mockActiveUser();
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(Duration.ofDays(7).toMillis());
        stubFamilySave();
        stubTokenSave();

        // Act
        refreshTokenService.createRefreshToken(user);
        refreshTokenService.createRefreshToken(user);

        // Assert
        InOrder inOrder = inOrder(refreshTokenFamilyRepository, refreshTokenRepository);
        inOrder.verify(refreshTokenFamilyRepository).save(refreshTokenFamilyCaptor.capture());
        inOrder.verify(refreshTokenRepository).save(refreshTokenCaptor.capture());
        inOrder.verify(refreshTokenFamilyRepository).save(refreshTokenFamilyCaptor.capture());
        inOrder.verify(refreshTokenRepository).save(refreshTokenCaptor.capture());
        inOrder.verifyNoMoreInteractions();

        List<RefreshTokenFamily> savedFamilies = refreshTokenFamilyCaptor.getAllValues();
        RefreshTokenFamily firstFamily = savedFamilies.get(0);
        RefreshTokenFamily secondFamily = savedFamilies.get(1);
        assertNotSame(firstFamily, secondFamily);
        assertSame(user, firstFamily.getUser());
        assertSame(user, secondFamily.getUser());

        List<RefreshToken> savedTokens = refreshTokenCaptor.getAllValues();
        RefreshToken firstToken = savedTokens.get(0);
        RefreshToken secondToken = savedTokens.get(1);

        assertSame(user, firstToken.getUser());
        assertSame(user, secondToken.getUser());
        assertSame(firstFamily, firstToken.getFamily());
        assertSame(secondFamily, secondToken.getFamily());
        assertNotNull(firstToken.getFamilyId());
        assertNotNull(secondToken.getFamilyId());
        assertNotEquals(firstToken.getFamilyId(), secondToken.getFamilyId());
    }

    @Test
    void createRefreshTokenFailsWhenUserIsNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> refreshTokenService.createRefreshToken(null));

        assertEquals("User must not be null", exception.getMessage());
        verifyNoInteractions(refreshTokenFamilyRepository, refreshTokenRepository, jwtProperties);
    }

    @Test
    void createRefreshTokenFailsWhenUserIdIsNull() {
        User user = mock(User.class);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> refreshTokenService.createRefreshToken(user));

        assertEquals("User Id must not be null", exception.getMessage());
        verifyNoInteractions(refreshTokenFamilyRepository, refreshTokenRepository, jwtProperties);
    }

    @Test
    void createRefreshTokenFailsWhenUserIsLocked() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getStatus()).thenReturn(UserStatus.LOCKED);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> refreshTokenService.createRefreshToken(user));

        assertEquals("User must be active", exception.getMessage());
        verifyNoInteractions(refreshTokenFamilyRepository, refreshTokenRepository, jwtProperties);
    }

    @Test
    void createRefreshTokenFailsWhenUserStatusIsNull() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> refreshTokenService.createRefreshToken(user));

        assertEquals("User must be active", exception.getMessage());
        verifyNoInteractions(refreshTokenFamilyRepository, refreshTokenRepository, jwtProperties);
    }

    @ParameterizedTest(name = "expiration = {0} ms")
    @ValueSource(longs = {0L, -1L})
    void createRefreshTokenFailsWhenExpirationIsNonPositive(long expiration) {
        User user = mockActiveUser();
        stubFamilySave();
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(expiration);

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> refreshTokenService.createRefreshToken(user));

        assertEquals("Refresh token expiration must be positive", exception.getMessage());
        verify(refreshTokenFamilyRepository).save(any(RefreshTokenFamily.class));
        verify(jwtProperties).getRefreshTokenExpiration();
        verifyNoInteractions(refreshTokenRepository);
    }

    @Test
    void createRefreshTokenFailsWhenFamilySaveFails() {
        User user = mockActiveUser();
        RuntimeException saveFailure = new RuntimeException("Failed to save refresh token family");
        when(refreshTokenFamilyRepository.save(any(RefreshTokenFamily.class))).thenThrow(saveFailure);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.createRefreshToken(user));

        assertSame(saveFailure, exception);
        verify(refreshTokenFamilyRepository).save(any(RefreshTokenFamily.class));
        verifyNoInteractions(refreshTokenRepository, jwtProperties);
    }

    @Test
    void createRefreshTokenFailsWhenRepositorySaveFails() {
        User user = mockActiveUser();
        stubFamilySave();
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(Duration.ofDays(7).toMillis());
        RuntimeException saveFailure = new RuntimeException("Failed to save refresh token");
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenThrow(saveFailure);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.createRefreshToken(user));

        assertSame(saveFailure, exception);
        InOrder inOrder = inOrder(refreshTokenFamilyRepository, jwtProperties, refreshTokenRepository);
        inOrder.verify(refreshTokenFamilyRepository).save(any(RefreshTokenFamily.class));
        inOrder.verify(jwtProperties).getRefreshTokenExpiration();
        inOrder.verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void validateRefreshTokenSuccessfully() {
        // Arrange
        User user = mockActiveUser();
        String rawToken = "valid-refresh-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken refreshToken = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(refreshToken));

        // Act
        RefreshToken result = refreshTokenService.validateRefreshToken(rawToken);

        // Assert
        assertSame(refreshToken, result);
        assertTrue(result.getFamily().isActive());
        assertTrue(result.isActive());
        verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository);
        verifyNoInteractions(refreshTokenFamilyRepository, jwtProperties);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "  ", "\t", "\n"})
    void validateRefreshTokenFailsWhenTokenIsNullOrBlank(String rawToken) {
        // Act
        InvalidRefreshTokenException exception = assertThrows(InvalidRefreshTokenException.class,
                () -> refreshTokenService.validateRefreshToken(rawToken));

        // Assert
        assertEquals("Token must not be null or blank", exception.getMessage());
        verifyNoInteractions(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void validateRefreshTokenFailsWhenTokenNotFound() {
        // Arrange
        String rawToken = "unknown-refresh-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.empty());

        // Act
        InvalidRefreshTokenException exception = assertThrows(InvalidRefreshTokenException.class,
                () -> refreshTokenService.validateRefreshToken(rawToken));

        // Assert
        assertEquals("Refresh token not found", exception.getMessage());
        verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository);
        verifyNoInteractions(refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void validateRefreshTokenFailsWhenFamilyIsRevoked() {
        // Arrange
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "revoked-family-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken refreshToken = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        refreshToken.getFamily().revoke();
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(refreshToken));

        // Act
        InvalidRefreshTokenException exception = assertThrows(InvalidRefreshTokenException.class,
                () -> refreshTokenService.validateRefreshToken(rawToken));

        // Assert
        assertEquals("Refresh token family is not active", exception.getMessage());
        assertTrue(refreshToken.getFamily().isRevoked());
        assertTrue(refreshToken.isActive());
        verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verify(user, never()).getStatus();
        verifyNoMoreInteractions(refreshTokenRepository);
        verifyNoInteractions(refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void validateRefreshTokenFailsWhenTokenIsExpired() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "expired-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken token = createToken(user, tokenHash, Instant.now().minusSeconds(60));

        assertValidationFails(rawToken, token, "Refresh token is not active");
        assertTrue(token.getFamily().isActive());
        assertTrue(token.isExpired());
        assertFalse(token.isRevoked());
        assertFalse(token.isActive());
        verify(user, never()).getStatus();
    }

    @Test
    void validateRefreshTokenFailsWhenTokenIsRevoked() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "revoked-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken token = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        token.revoke();

        assertValidationFails(rawToken, token, "Refresh token is not active");
        assertTrue(token.getFamily().isActive());
        assertTrue(token.isRevoked());
        assertFalse(token.isExpired());
        assertFalse(token.isActive());
        verify(user, never()).getStatus();
    }

    @Test
    void validateRefreshTokenFailsWhenUserIsLocked() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getStatus()).thenReturn(UserStatus.LOCKED);
        String rawToken = "locked-user-token";
        RefreshToken token = createToken(user, refreshTokenService.hashToken(rawToken),
                Instant.now().plusSeconds(3600));

        assertValidationFails(rawToken, token, "User is not active");
        assertTrue(token.getFamily().isActive());
        assertTrue(token.isActive());
        verify(user).getStatus();
    }

    @Test
    void validateRefreshTokenFailsWhenUserStatusIsNull() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getStatus()).thenReturn(null);
        String rawToken = "null-status-token";
        RefreshToken token = createToken(user, refreshTokenService.hashToken(rawToken),
                Instant.now().plusSeconds(3600));

        assertValidationFails(rawToken, token, "User is not active");
        assertTrue(token.getFamily().isActive());
        assertTrue(token.isActive());
        verify(user).getStatus();
    }

    @Test
    void revokeRefreshTokenSuccessfully() {
        // Arrange
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "active-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken token = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        RefreshTokenFamily family = token.getFamily();
        stubRevokeTokenLookup(token);

        // Act
        refreshTokenService.revokeRefreshToken(rawToken);

        // Assert
        assertTrue(token.isRevoked());
        assertFalse(token.isActive());
        assertNotNull(token.getRevokedAt());
        assertNull(token.getReplacedByToken());
        assertFalse(token.isRotated());
        assertTrue(family.isActive());
        assertNull(family.getRevokedAt());

        verifySingleTokenRevocation(tokenHash, family);
    }

    private void verifySingleTokenRevocation(String tokenHash, RefreshTokenFamily family) {
        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(family.getId());
        inOrder.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verify(refreshTokenRepository, never()).revokeAllByFamilyId(any(UUID.class), any(Instant.class));
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "  ", "\t", "\n"})
    void revokeRefreshTokenDoesNothingWhenTokenIsNullOrBlank(String rawToken) {
        assertDoesNotThrow(() -> refreshTokenService.revokeRefreshToken(rawToken));

        verifyNoInteractions(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void revokeRefreshTokenDoesNothingWhenFamilyIdNotFound() {
        // Arrange
        String rawToken = "unknown-family-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        when(refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)).thenReturn(Optional.empty());

        // Act & Assert
        assertDoesNotThrow(() -> refreshTokenService.revokeRefreshToken(rawToken));

        // Verify
        verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository);
        verifyNoInteractions(refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void revokeRefreshTokenDoesNothingWhenFamilyNotFound() {
        // Arrange
        String rawToken = "missing-family-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        UUID missingFamilyId = UUID.randomUUID();
        when(refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)).thenReturn(Optional.of(missingFamilyId));
        when(refreshTokenFamilyRepository.findByIdForUpdate(missingFamilyId)).thenReturn(Optional.empty());

        // Act & Assert
        assertDoesNotThrow(() -> refreshTokenService.revokeRefreshToken(rawToken));

        // Verify
        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(missingFamilyId);
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void revokeRefreshTokenDoesNothingWhenTokenNotFoundAfterLock() {
        // Arrange
        String rawToken = "unknown-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        User user = mock(User.class);
        RefreshTokenFamily family = createFamily(user);
        stubFamilyLock(tokenHash, family);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.empty());

        // Act & Assert
        assertDoesNotThrow(() -> refreshTokenService.revokeRefreshToken(rawToken));
        assertTrue(family.isActive());
        assertNull(family.getRevokedAt());

        // Verify
        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(family.getId());
        inOrder.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void revokeRefreshTokenSuccessfullyWhenTokenIsExpired() {
        // Arrange
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "expired-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken token = createToken(user, tokenHash, Instant.now().minusSeconds(60));
        RefreshTokenFamily family = token.getFamily();
        assertTrue(token.isExpired());
        assertFalse(token.isRevoked());
        stubRevokeTokenLookup(token);

        // Act & Assert
        assertDoesNotThrow(() -> refreshTokenService.revokeRefreshToken(rawToken));
        assertTrue(token.isRevoked());
        assertNotNull(token.getRevokedAt());
        assertTrue(token.isExpired());
        assertFalse(token.isRotated());
        assertTrue(family.isActive());

        // Verify
        verifySingleTokenRevocation(tokenHash, family);
    }

    @Test
    void revokeRefreshTokenDoesNotChangeRevokedAtWhenAlreadyRevoked() {
        // Arrange
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "revoked-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken token = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        RefreshTokenFamily family = token.getFamily();
        Instant originalRevokedAt = Instant.now().minusSeconds(60);
        ReflectionTestUtils.setField(token, "revokedAt", originalRevokedAt);
        stubRevokeTokenLookup(token);

        // Act & Assert
        assertDoesNotThrow(() -> refreshTokenService.revokeRefreshToken(rawToken));
        assertTrue(token.isRevoked());
        assertFalse(token.isActive());
        assertEquals(originalRevokedAt, token.getRevokedAt());
        assertFalse(token.isRotated());
        assertTrue(family.isActive());

        // Verify
        verifySingleTokenRevocation(tokenHash, family);
    }

    @Test
    void revokeRefreshTokenDoesNotRevokeFamilyWhenTokenIsRotated() {
        // Arrange
        String rawToken = "rotated-token";
        RefreshToken oldToken = stubRotatedTokenLookup(rawToken);
        RefreshToken newToken = oldToken.getReplacedByToken();
        RefreshTokenFamily family = oldToken.getFamily();
        Instant originalRevokedAt = Instant.now().minusSeconds(60);
        ReflectionTestUtils.setField(oldToken, "revokedAt", originalRevokedAt);

        // Act & Assert
        assertDoesNotThrow(() -> refreshTokenService.revokeRefreshToken(rawToken));
        assertTrue(oldToken.isRevoked());
        assertTrue(oldToken.isRotated());
        assertEquals(originalRevokedAt, oldToken.getRevokedAt());
        assertSame(newToken, oldToken.getReplacedByToken());
        assertTrue(newToken.isActive());
        assertTrue(family.isActive());

        // Verify
        verifySingleTokenRevocation(oldToken.getTokenHash(), family);
    }

    @Test
    void revokeRefreshTokenSuccessfullyWhenUserIsLocked() {
        // Arrange
        User user = new User("locked@example.com", "0901234567");
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(user, "status", UserStatus.LOCKED);
        String rawToken = "locked-user-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken token = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        RefreshTokenFamily family = token.getFamily();
        stubRevokeTokenLookup(token);

        // Act & Assert
        assertDoesNotThrow(() -> refreshTokenService.revokeRefreshToken(rawToken));
        assertTrue(token.isRevoked());
        assertNotNull(token.getRevokedAt());
        assertFalse(token.isRotated());
        assertTrue(family.isActive());
        assertEquals(UserStatus.LOCKED, user.getStatus());

        // Verify
        verifySingleTokenRevocation(tokenHash, family);
    }

    @Test
    void rotateRefreshTokenSuccessfully() {
        // Arrange
        User user = mockActiveUser();
        String rawToken = refreshTokenService.generateToken();
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken oldToken = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        RefreshTokenFamily family = oldToken.getFamily();
        stubFamilyLock(tokenHash, family);
        long expiration = Duration.ofDays(7).toMillis();
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(oldToken));
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(expiration);
        stubTokenSave();

        // Act
        Instant before = Instant.now();
        RefreshTokenRotationResult result = refreshTokenService.rotateRefreshToken(rawToken);
        Instant after = Instant.now();

        // Assert
        assertNotNull(result);
        assertEquals(RefreshTokenRotationStatus.SUCCESS, result.status());
        assertSame(user, result.user());
        String newRawToken = result.refreshToken();

        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(family.getId());
        inOrder.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        //noinspection ResultOfMethodCallIgnored
        inOrder.verify(jwtProperties).getRefreshTokenExpiration();
        inOrder.verify(refreshTokenRepository).save(refreshTokenCaptor.capture());
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verify(refreshTokenRepository, never()).revokeAllByFamilyId(any(UUID.class), any(Instant.class));
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
        RefreshToken newToken = refreshTokenCaptor.getValue();

        assertNotNull(newRawToken);
        assertTrue(newRawToken.matches("[A-Za-z0-9_-]{43}"));
        assertNotEquals(rawToken, newRawToken);
        assertSame(user, newToken.getUser());
        assertSame(family, newToken.getFamily());
        assertEquals(family.getId(), newToken.getFamilyId());
        assertTrue(family.isActive());
        assertEquals(refreshTokenService.hashToken(newRawToken), newToken.getTokenHash());
        assertNotEquals(tokenHash, newToken.getTokenHash());
        assertFalse(newToken.getExpiresAt().isBefore(before.plusMillis(expiration)));
        assertFalse(newToken.getExpiresAt().isAfter(after.plusMillis(expiration)));
        assertTrue(newToken.isActive());
        assertNull(newToken.getRevokedAt());
        assertNull(newToken.getReplacedByToken());

        assertTrue(oldToken.isRevoked());
        assertFalse(oldToken.isActive());
        assertTrue(oldToken.isRotated());
        assertNotNull(oldToken.getRevokedAt());
        assertSame(newToken, oldToken.getReplacedByToken());
    }

    @Test
    void rotateRefreshTokenDetectsReuse() {
        // Arrange
        String rawToken = refreshTokenService.generateToken();
        RefreshToken oldToken = stubRotatedTokenLookup(rawToken);
        RefreshTokenFamily family = oldToken.getFamily();
        UUID familyId = family.getId();
        when(refreshTokenRepository.revokeAllByFamilyId(eq(familyId), any(Instant.class))).thenReturn(1);

        // Act
        RefreshTokenRotationResult result = refreshTokenService.rotateRefreshToken(rawToken);

        // Assert
        assertNotNull(result);
        assertEquals(RefreshTokenRotationStatus.REUSE_DETECTED, result.status());
        assertNull(result.user());
        assertNull(result.refreshToken());
        assertTrue(family.isRevoked());
        assertNotNull(family.getRevokedAt());
        assertTrue(oldToken.isRotated());

        verifyReuseRevocation(oldToken.getTokenHash(), family);
    }

    private void verifyReuseRevocation(String tokenHash, RefreshTokenFamily family) {
        UUID familyId = family.getId();
        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        inOrder.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        inOrder.verify(refreshTokenRepository).revokeAllByFamilyId(familyId, family.getRevokedAt());
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void rotateRefreshTokenDetectsReuseEvenWhenTokenIsExpired() {
        // Arrange
        String rawToken = refreshTokenService.generateToken();
        RefreshToken oldToken = stubRotatedTokenLookup(rawToken);
        RefreshTokenFamily family = oldToken.getFamily();
        ReflectionTestUtils.setField(oldToken, "expiresAt", Instant.now().minusSeconds(60));

        assertTrue(oldToken.isExpired());
        assertTrue(oldToken.isRotated());
        when(refreshTokenRepository.revokeAllByFamilyId(eq(family.getId()), any(Instant.class))).thenReturn(1);

        // Act
        RefreshTokenRotationResult result = refreshTokenService.rotateRefreshToken(rawToken);

        // Assert
        assertNotNull(result);
        assertEquals(RefreshTokenRotationStatus.REUSE_DETECTED, result.status());
        assertNull(result.user());
        assertNull(result.refreshToken());
        assertTrue(family.isRevoked());
        assertNotNull(family.getRevokedAt());
        assertTrue(oldToken.isExpired());
        assertTrue(oldToken.isRotated());

        verifyReuseRevocation(oldToken.getTokenHash(), family);
    }

    @Test
    void rotateRefreshTokenDetectsReuseWhenFamilyIsAlreadyRevoked() {
        // Arrange
        String rawToken = refreshTokenService.generateToken();
        RefreshToken oldToken = stubRotatedTokenLookup(rawToken);
        RefreshTokenFamily family = oldToken.getFamily();
        RefreshToken newToken = oldToken.getReplacedByToken();
        Instant originalRevokedAt = Instant.now().minusSeconds(60);
        ReflectionTestUtils.setField(family, "revokedAt", originalRevokedAt);
        newToken.revoke();
        assertTrue(family.isRevoked());
        when(refreshTokenRepository.revokeAllByFamilyId(family.getId(), originalRevokedAt)).thenReturn(0);

        // Act
        RefreshTokenRotationResult result = refreshTokenService.rotateRefreshToken(rawToken);

        // Assert
        assertNotNull(result);
        assertEquals(RefreshTokenRotationStatus.REUSE_DETECTED, result.status());
        assertNull(result.user());
        assertNull(result.refreshToken());
        assertTrue(family.isRevoked());
        assertEquals(originalRevokedAt, family.getRevokedAt());
        assertTrue(oldToken.isRotated());
        assertTrue(newToken.isRevoked());

        verifyReuseRevocation(oldToken.getTokenHash(), family);
    }

    @Test
    void rotateRefreshTokenWhenRevokeFamilyFails() {
        String rawToken = refreshTokenService.generateToken();
        RefreshToken oldToken = stubRotatedTokenLookup(rawToken);
        UUID rotatedFamilyId = oldToken.getFamilyId();
        RuntimeException failure = new RuntimeException("Failed to revoke token family");
        when(refreshTokenRepository.revokeAllByFamilyId(eq(rotatedFamilyId), any(Instant.class))).thenThrow(failure);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.rotateRefreshToken(rawToken));

        assertSame(failure, exception);
        verifyReuseInteractions(rawToken, rotatedFamilyId);
    }

    private RefreshToken stubRotatedTokenLookup(String rawToken) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken oldToken = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        RefreshTokenFamily family = oldToken.getFamily();
        RefreshToken newToken = new RefreshToken(user, "new-token-hash", oldToken.getExpiresAt(), family);
        oldToken.rotate(newToken);

        stubFamilyLock(tokenHash, family);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(oldToken));
        return oldToken;
    }

    private void verifyReuseInteractions(String rawToken, UUID familyId) {
        String tokenHash = refreshTokenService.hashToken(rawToken);
        verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verify(refreshTokenRepository).revokeAllByFamilyId(eq(familyId), any(Instant.class));
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
        verifyNoInteractions(jwtProperties);
        verifyNoMoreInteractions(refreshTokenRepository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "  ", "\t", "\n"})
    void rotateRefreshTokenFailsWhenTokenIsNullOrBlank(String rawToken) {
        assertRotationFails(rawToken, "Token must not be null or blank");
        verifyNoInteractions(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void rotateRefreshTokenFailsWhenFamilyIdNotFound() {
        // Arrange
        String rawToken = "unknown-family-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        when(refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)).thenReturn(Optional.empty());

        // Act
        assertRotationFails(rawToken, "Refresh token family not found");

        // Assert
        verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository);
        verifyNoInteractions(refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void rotateRefreshTokenFailsWhenFamilyNotFound() {
        // Arrange
        String rawToken = "missing-family-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        UUID missingFamilyId = UUID.randomUUID();
        when(refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)).thenReturn(Optional.of(missingFamilyId));
        when(refreshTokenFamilyRepository.findByIdForUpdate(missingFamilyId)).thenReturn(Optional.empty());

        // Act
        assertRotationFails(rawToken, "Refresh token family not found");

        // Assert
        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(missingFamilyId);
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }
    @Test
    void rotateRefreshTokenFailsWhenFamilyIsRevoked() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "revoked-family-token";
        RefreshToken token = createToken(user, refreshTokenService.hashToken(rawToken),
                Instant.now().plusSeconds(3600));
        token.getFamily().revoke();

        assertRotationStateValidationFails(rawToken, token, "Refresh token family is not active");
        assertTrue(token.getFamily().isRevoked());
        assertTrue(token.isActive());
        verify(user, never()).getStatus();
    }
    @Test
    void rotateRefreshTokenFailsWhenTokenNotFoundAfterLock() {
        // Arrange
        String rawToken = "unknown-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        User user = mock(User.class);
        RefreshTokenFamily family = createFamily(user);
        stubFamilyLock(tokenHash, family);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.empty());

        // Act
        assertRotationFails(rawToken, "Refresh token not found");

        // Assert
        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(family.getId());
        inOrder.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
        assertTrue(family.isActive());
    }

    @Test
    void rotateRefreshTokenFailsWhenTokenIsExpired() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "expired-token";
        RefreshToken token = createToken(user, refreshTokenService.hashToken(rawToken),
                Instant.now().minusSeconds(60));

        assertRotationStateValidationFails(rawToken, token, "Refresh token is not active");
        assertTrue(token.getFamily().isActive());
        assertTrue(token.isExpired());
        assertFalse(token.isRevoked());
        verify(user, never()).getStatus();
    }

    @Test
    void rotateRefreshTokenFailsWhenTokenIsRevoked() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        String rawToken = "revoked-token";
        RefreshToken token = createToken(user, refreshTokenService.hashToken(rawToken),
                Instant.now().plusSeconds(3600));
        token.revoke();

        assertRotationStateValidationFails(rawToken, token, "Refresh token is not active");
        assertTrue(token.getFamily().isActive());
        assertFalse(token.isExpired());
        assertTrue(token.isRevoked());
        assertFalse(token.isRotated());
        verify(user, never()).getStatus();
    }

    @Test
    void rotateRefreshTokenFailsWhenUserIsLocked() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getStatus()).thenReturn(UserStatus.LOCKED);
        String rawToken = "locked-user-token";
        RefreshToken token = createToken(user, refreshTokenService.hashToken(rawToken),
                Instant.now().plusSeconds(3600));

        assertRotationStateValidationFails(rawToken, token, "User is not active");
        assertTrue(token.getFamily().isActive());
        assertTrue(token.isActive());
        verify(user).getStatus();
    }

    @Test
    void rotateRefreshTokenFailsWhenUserStatusIsNull() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getStatus()).thenReturn(null);
        String rawToken = "null-status-token";
        RefreshToken token = createToken(user, refreshTokenService.hashToken(rawToken),
                Instant.now().plusSeconds(3600));

        assertRotationStateValidationFails(rawToken, token, "User is not active");
        assertTrue(token.getFamily().isActive());
        assertTrue(token.isActive());
        verify(user).getStatus();
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L})
    void rotateRefreshTokenFailsWhenExpirationIsNonPositive(long expiration) {
        // Arrange
        User user = mockActiveUser();
        String rawToken = "old-refresh-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken oldToken = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        RefreshTokenFamily family = oldToken.getFamily();
        stubFamilyLock(tokenHash, family);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(oldToken));
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(expiration);

        // Act
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> refreshTokenService.rotateRefreshToken(rawToken));

        // Assert
        assertEquals("Refresh token expiration must be positive", exception.getMessage());
        assertTrue(family.isActive());
        assertOldTokenRemainsActive(oldToken);
        assertFalse(oldToken.isRotated());

        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(family.getId());
        inOrder.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        //noinspection ResultOfMethodCallIgnored
        inOrder.verify(jwtProperties).getRefreshTokenExpiration();
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verify(refreshTokenRepository, never()).revokeAllByFamilyId(any(UUID.class), any(Instant.class));
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void rotateRefreshTokenFailsWhenRepositorySaveFails() {
        // Arrange
        User user = mockActiveUser();
        String rawToken = "old-refresh-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshToken oldToken = createToken(user, tokenHash, Instant.now().plusSeconds(3600));
        RefreshTokenFamily family = oldToken.getFamily();
        stubFamilyLock(tokenHash, family);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(oldToken));
        when(jwtProperties.getRefreshTokenExpiration()).thenReturn(Duration.ofDays(7).toMillis());
        RuntimeException saveFailure = new RuntimeException("Failed to save refresh token");
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenThrow(saveFailure);

        // Act
        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.rotateRefreshToken(rawToken));

        // Assert
        assertSame(saveFailure, exception);
        assertTrue(family.isActive());
        assertOldTokenRemainsActive(oldToken);
        assertFalse(oldToken.isRotated());

        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(family.getId());
        inOrder.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        //noinspection ResultOfMethodCallIgnored
        inOrder.verify(jwtProperties).getRefreshTokenExpiration();
        inOrder.verify(refreshTokenRepository).save(any(RefreshToken.class));
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verify(refreshTokenRepository, never()).revokeAllByFamilyId(any(UUID.class), any(Instant.class));
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void revokeTokenFamilySuccessfully() {
        // Arrange
        User user = mock(User.class);
        RefreshTokenFamily family = createFamily(user);
        UUID familyId = family.getId();
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenReturn(Optional.of(family));
        when(refreshTokenRepository.revokeAllByFamilyId(eq(familyId), any(Instant.class))).thenReturn(3);

        // Act
        Instant before = Instant.now();
        int revokedCount = refreshTokenService.revokeTokenFamily(familyId);
        Instant after = Instant.now();

        // Assert
        assertEquals(3, revokedCount);
        assertTrue(family.isRevoked());
        assertFalse(family.isActive());
        Instant revokedAt = family.getRevokedAt();
        assertNotNull(revokedAt);
        assertFalse(revokedAt.isBefore(before));
        assertFalse(revokedAt.isAfter(after));

        // Verify
        InOrder inOrder = inOrder(refreshTokenFamilyRepository, refreshTokenRepository);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        inOrder.verify(refreshTokenRepository).revokeAllByFamilyId(familyId, revokedAt);
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
        verifyNoMoreInteractions(refreshTokenFamilyRepository, refreshTokenRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void revokeTokenFamilyFailsWhenFamilyIdIsNull() {
        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> refreshTokenService.revokeTokenFamily(null));

        assertEquals("FamilyId must not be null", exception.getMessage());

        // Verify
        verifyNoInteractions(refreshTokenFamilyRepository, refreshTokenRepository, jwtProperties);
    }

    @Test
    void revokeTokenFamilyReturnsZeroWhenFamilyNotFound() {
        // Arrange
        UUID familyId = UUID.randomUUID();
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenReturn(Optional.empty());

        // Act
        int revokedCount = refreshTokenService.revokeTokenFamily(familyId);

        // Assert
        assertEquals(0, revokedCount);

        // Verify
        verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        verifyNoMoreInteractions(refreshTokenFamilyRepository);
        verifyNoInteractions(refreshTokenRepository, jwtProperties);
    }

    @Test
    void revokeTokenFamilySuccessfullyWhenFamilyIsAlreadyRevoked() {
        // Arrange
        User user = mock(User.class);
        RefreshTokenFamily family = createFamily(user);
        UUID familyId = family.getId();
        Instant originalRevokedAt = Instant.now().minusSeconds(60);
        ReflectionTestUtils.setField(family, "revokedAt", originalRevokedAt);
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenReturn(Optional.of(family));
        when(refreshTokenRepository.revokeAllByFamilyId(familyId, originalRevokedAt)).thenReturn(2);

        // Act
        int revokedCount = refreshTokenService.revokeTokenFamily(familyId);

        // Assert
        assertEquals(2, revokedCount);
        assertTrue(family.isRevoked());
        assertFalse(family.isActive());
        assertEquals(originalRevokedAt, family.getRevokedAt());

        // Verify
        InOrder inOrder = inOrder(refreshTokenFamilyRepository, refreshTokenRepository);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        inOrder.verify(refreshTokenRepository).revokeAllByFamilyId(familyId, originalRevokedAt);
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
        verifyNoMoreInteractions(refreshTokenFamilyRepository, refreshTokenRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void revokeTokenFamilyIsIdempotent() {
        // Arrange
        User user = mock(User.class);
        RefreshTokenFamily family = createFamily(user);
        UUID familyId = family.getId();
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenReturn(Optional.of(family));
        when(refreshTokenRepository.revokeAllByFamilyId(eq(familyId), any(Instant.class)))
                .thenReturn(3, 0);

        // Act & Assert - First revocation
        int firstRevokedCount = refreshTokenService.revokeTokenFamily(familyId);
        assertEquals(3, firstRevokedCount);
        assertTrue(family.isRevoked());
        Instant originalRevokedAt = family.getRevokedAt();
        assertNotNull(originalRevokedAt);

        // Act & Assert - Second revocation
        int secondRevokedCount = refreshTokenService.revokeTokenFamily(familyId);
        assertEquals(0, secondRevokedCount);
        assertTrue(family.isRevoked());
        assertFalse(family.isActive());
        assertEquals(originalRevokedAt, family.getRevokedAt());

        // Verify
        InOrder inOrder = inOrder(refreshTokenFamilyRepository, refreshTokenRepository);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        inOrder.verify(refreshTokenRepository).revokeAllByFamilyId(familyId, originalRevokedAt);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        inOrder.verify(refreshTokenRepository).revokeAllByFamilyId(familyId, originalRevokedAt);
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
        verifyNoMoreInteractions(refreshTokenFamilyRepository, refreshTokenRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void revokeTokenFamilyFailsWhenFamilyLockFails() {
        // Arrange
        UUID familyId = UUID.randomUUID();
        RuntimeException lockFailure = new RuntimeException("Failed to lock refresh token family");
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenThrow(lockFailure);

        // Act & Assert
        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.revokeTokenFamily(familyId));
        assertSame(lockFailure, exception);

        // Verify
        verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        verifyNoMoreInteractions(refreshTokenFamilyRepository);
        verifyNoInteractions(refreshTokenRepository, jwtProperties);
    }

    @Test
    void revokeTokenFamilyFailsWhenBulkUpdateFails() {
        // Arrange
        User user = mock(User.class);
        RefreshTokenFamily family = createFamily(user);
        UUID familyId = family.getId();
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenReturn(Optional.of(family));
        RuntimeException updateFailure = new RuntimeException("Failed to revoke refresh tokens");
        when(refreshTokenRepository.revokeAllByFamilyId(eq(familyId), any(Instant.class)))
                .thenThrow(updateFailure);

        // Act & Assert
        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.revokeTokenFamily(familyId));
        assertSame(updateFailure, exception);
        assertTrue(family.isRevoked());
        assertNotNull(family.getRevokedAt());

        // Verify
        InOrder inOrder = inOrder(refreshTokenFamilyRepository, refreshTokenRepository);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        inOrder.verify(refreshTokenRepository).revokeAllByFamilyId(familyId, family.getRevokedAt());
        verify(refreshTokenFamilyRepository, never()).save(any(RefreshTokenFamily.class));
        verify(refreshTokenRepository, never()).save(any(RefreshToken.class));
        verifyNoMoreInteractions(refreshTokenFamilyRepository, refreshTokenRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void revokeTokenFamilyByRawTokenSuccessfully() {
        User user = mock(User.class);
        RefreshTokenFamily family = createFamily(user);
        String rawToken = "raw-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        stubFamilyLock(tokenHash, family);

        assertDoesNotThrow(() -> refreshTokenService.revokeTokenFamilyByRawToken(rawToken));

        assertTrue(family.isRevoked());
        assertNotNull(family.getRevokedAt());
        verifyFamilyRevocationByRawToken(tokenHash, family);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "  ", "\t", "\n"})
    void revokeTokenFamilyByRawTokenDoesNothingWhenTokenIsNullOrBlank(String rawToken) {
        assertDoesNotThrow(() -> refreshTokenService.revokeTokenFamilyByRawToken(rawToken));

        verifyNoInteractions(refreshTokenRepository, refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void revokeTokenFamilyByRawTokenDoesNothingWhenTokenNotFound() {
        String rawToken = "unknown-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        when(refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> refreshTokenService.revokeTokenFamilyByRawToken(rawToken));

        verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository);
        verifyNoInteractions(refreshTokenFamilyRepository, jwtProperties);
    }

    @Test
    void revokeTokenFamilyByRawTokenDoesNothingWhenFamilyNotFound() {
        String rawToken = "missing-family-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        UUID familyId = UUID.randomUUID();
        when(refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)).thenReturn(Optional.of(familyId));
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> refreshTokenService.revokeTokenFamilyByRawToken(rawToken));

        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void revokeTokenFamilyByRawTokenWhenFamilyAlreadyRevoked() {
        String rawToken = "revoked-family-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshTokenFamily family = createFamily(mock(User.class));
        Instant originalRevokedAt = Instant.now().minusSeconds(60);
        ReflectionTestUtils.setField(family, "revokedAt", originalRevokedAt);
        stubFamilyLock(tokenHash, family);

        assertDoesNotThrow(() -> refreshTokenService.revokeTokenFamilyByRawToken(rawToken));

        assertTrue(family.isRevoked());
        assertEquals(originalRevokedAt, family.getRevokedAt());
        verifyFamilyRevocationByRawToken(tokenHash, family);
    }

    @Test
    void revokeTokenFamilyByRawTokenFailsWhenFamilyLockFails() {
        String rawToken = "family-lock-failure-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        UUID familyId = UUID.randomUUID();
        RuntimeException lockFailure = new RuntimeException("Failed to lock refresh token family");
        when(refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)).thenReturn(Optional.of(familyId));
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenThrow(lockFailure);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.revokeTokenFamilyByRawToken(rawToken));

        assertSame(lockFailure, exception);
        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(familyId);
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }

    @Test
    void revokeTokenFamilyByRawTokenFailsWhenBulkUpdateFails() {
        String rawToken = "bulk-update-failure-token";
        String tokenHash = refreshTokenService.hashToken(rawToken);
        RefreshTokenFamily family = createFamily(mock(User.class));
        stubFamilyLock(tokenHash, family);
        RuntimeException updateFailure = new RuntimeException("Failed to revoke refresh tokens");
        when(refreshTokenRepository.revokeAllByFamilyId(eq(family.getId()), any(Instant.class)))
                .thenThrow(updateFailure);

        RuntimeException exception = assertThrows(RuntimeException.class,
                () -> refreshTokenService.revokeTokenFamilyByRawToken(rawToken));

        assertSame(updateFailure, exception);
        assertTrue(family.isRevoked());
        assertNotNull(family.getRevokedAt());
        verifyFamilyRevocationByRawToken(tokenHash, family);
    }

    private void verifyFamilyRevocationByRawToken(String tokenHash, RefreshTokenFamily family) {
        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(family.getId());
        inOrder.verify(refreshTokenRepository).revokeAllByFamilyId(family.getId(), family.getRevokedAt());
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }

    private void assertOldTokenRemainsActive(RefreshToken oldToken) {
        assertTrue(oldToken.isActive());
        assertFalse(oldToken.isRevoked());
        assertNull(oldToken.getRevokedAt());
        assertNull(oldToken.getReplacedByToken());
    }

    private void assertRotationFails(String rawToken, String expectedMessage) {
        InvalidRefreshTokenException exception = assertThrows(InvalidRefreshTokenException.class,
                () -> refreshTokenService.rotateRefreshToken(rawToken));
        assertEquals(expectedMessage, exception.getMessage());
    }

    private void assertRotationStateValidationFails(String rawToken, RefreshToken refreshToken,
                                                    String expectedMessage) {
        String tokenHash = refreshToken.getTokenHash();
        RefreshTokenFamily family = refreshToken.getFamily();
        stubFamilyLock(tokenHash, family);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(refreshToken));
        Instant originalRevokedAt = refreshToken.getRevokedAt();
        RefreshToken originalReplacedByToken = refreshToken.getReplacedByToken();

        assertRotationFails(rawToken, expectedMessage);

        assertEquals(originalRevokedAt, refreshToken.getRevokedAt());
        assertSame(originalReplacedByToken, refreshToken.getReplacedByToken());

        InOrder inOrder = inOrder(refreshTokenRepository, refreshTokenFamilyRepository);
        inOrder.verify(refreshTokenRepository).findFamilyIdByTokenHash(tokenHash);
        inOrder.verify(refreshTokenFamilyRepository).findByIdForUpdate(family.getId());
        inOrder.verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository, refreshTokenFamilyRepository);
        verifyNoInteractions(jwtProperties);
    }

    private void stubRevokeTokenLookup(RefreshToken refreshToken) {
        String tokenHash = refreshToken.getTokenHash();
        RefreshTokenFamily family = refreshToken.getFamily();
        stubFamilyLock(tokenHash, family);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(refreshToken));
    }

    private void assertValidationFails(String rawToken, RefreshToken token, String expectedMessage) {
        String tokenHash = token.getTokenHash();
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        InvalidRefreshTokenException exception = assertThrows(InvalidRefreshTokenException.class,
                () -> refreshTokenService.validateRefreshToken(rawToken));

        assertEquals(expectedMessage, exception.getMessage());
        verify(refreshTokenRepository).findByTokenHash(tokenHash);
        verifyNoMoreInteractions(refreshTokenRepository);
        verifyNoInteractions(refreshTokenFamilyRepository, jwtProperties);
    }

    private RefreshTokenFamily createFamily(User user) {
        RefreshTokenFamily family = new RefreshTokenFamily(user);
        ReflectionTestUtils.setField(family, "id", UUID.randomUUID());
        return family;
    }

    private RefreshToken createToken(User user, String tokenHash, Instant expiresAt) {
        return new RefreshToken(user, tokenHash, expiresAt, createFamily(user));
    }

    private void stubFamilySave() {
        when(refreshTokenFamilyRepository.save(any(RefreshTokenFamily.class))).thenAnswer(invocation -> {
            RefreshTokenFamily family = invocation.getArgument(0);
            ReflectionTestUtils.setField(family, "id", UUID.randomUUID());
            return family;
        });
    }

    private void stubFamilyLock(String tokenHash, RefreshTokenFamily family) {
        UUID familyId = family.getId();
        when(refreshTokenRepository.findFamilyIdByTokenHash(tokenHash)).thenReturn(Optional.of(familyId));
        when(refreshTokenFamilyRepository.findByIdForUpdate(familyId)).thenReturn(Optional.of(family));
    }

    private void stubTokenSave() {
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private User mockActiveUser() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        when(user.getStatus()).thenReturn(UserStatus.ACTIVE);
        return user;
    }
}
