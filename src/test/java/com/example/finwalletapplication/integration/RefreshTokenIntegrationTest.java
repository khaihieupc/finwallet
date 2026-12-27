package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.auth.dto.LoginRequest;
import com.example.finwalletapplication.auth.dto.LogoutRequest;
import com.example.finwalletapplication.auth.dto.RefreshTokenRequest;
import com.example.finwalletapplication.auth.entity.RefreshToken;
import com.example.finwalletapplication.auth.entity.RefreshTokenFamily;
import com.example.finwalletapplication.auth.repository.RefreshTokenFamilyRepository;
import com.example.finwalletapplication.auth.repository.RefreshTokenRepository;
import com.example.finwalletapplication.auth.service.RefreshTokenTransactionService;
import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HexFormat;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RefreshTokenIntegrationTest extends AbstractIntegrationTest {
    private static final String EMAIL = "user@example.com";
    private static final String PASSWORD = "Password123!";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository tokenRepository;

    @Autowired
    private RefreshTokenFamilyRepository familyRepository;
    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private RefreshTokenTransactionService refreshTokenTransactionService;

    @Test
    void shouldRotateRefreshTokenSuccessfully() throws Exception {
        User user = createUser();
        String originalRawToken = login();
        RefreshToken original = findToken(originalRawToken);

        ResultActions response = refresh(originalRawToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").value(900))
                .andExpect(jsonPath("$.data.refreshTokenExpiresIn").value(604800));

        String accessToken = responseToken(response, "accessToken");
        String replacementRawToken = responseToken(response, "refreshToken");
        assertTrue(jwtService.validateToken(accessToken));
        Claims claims = jwtService.extractClaims(accessToken);
        assertEquals(user.getId().toString(), claims.getSubject());
        assertEquals(EMAIL, claims.get("email", String.class));
        assertEquals(UserRole.CUSTOMER.name(), claims.get("role", String.class));
        assertNotNull(claims.getIssuedAt());
        assertNotNull(claims.getExpiration());
        assertTrue(claims.getExpiration().toInstant().isAfter(Instant.now()));
        assertEquals(900_000L, claims.getExpiration().getTime() - claims.getIssuedAt().getTime());
        assertFalse(claims.containsKey("password"));
        assertFalse(claims.containsKey("passwordHash"));
        assertNotEquals(originalRawToken, replacementRawToken);

        RefreshToken reloaded = findToken(originalRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        assertEquals(original.getId(), reloaded.getId());
        assertTrue(reloaded.isRotated());
        assertFalse(reloaded.isActive());
        assertTrue(reloaded.isRevoked());
        assertNotNull(reloaded.getRevokedAt());
        assertNotEquals(reloaded.getId(), replacement.getId());
        assertEquals(original.getTokenHash(), reloaded.getTokenHash());
        assertNotEquals(reloaded.getTokenHash(), replacement.getTokenHash());
        assertEquals(original.getFamilyId(), reloaded.getFamilyId());
        assertEquals(user.getId(), reloaded.getUser().getId());
        assertNotNull(reloaded.getReplacedByToken());
        assertEquals(replacement.getId(), reloaded.getReplacedByToken().getId());
        assertEquals(original.getFamilyId(), replacement.getFamilyId());
        assertEquals(user.getId(), replacement.getUser().getId());
        assertTrue(replacement.isActive());
        assertFalse(replacement.isRotated());
        assertNull(replacement.getRevokedAt());
        assertNull(replacement.getReplacedByToken());
        assertTrue(findFamily(replacement).isActive());
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldRotateRefreshTokenMultipleTimes() throws Exception {
        // Arrange: Create User + Login
        User user = createUser();
        String firstRawToken = login();

        // Act: Refresh T1 -> T2
        String secondRawToken = responseToken(
                refresh(firstRawToken).andExpect(status().isOk()), "refreshToken");

        // Act: Refresh T2 -> T3
        String thirdRawToken = responseToken(
                refresh(secondRawToken).andExpect(status().isOk()), "refreshToken");

        // Assert: Reload T1, T2, T3
        RefreshToken first = findToken(firstRawToken);
        RefreshToken second = findToken(secondRawToken);
        RefreshToken third = findToken(thirdRawToken);

        assertNotEquals(firstRawToken, secondRawToken);
        assertNotEquals(firstRawToken, thirdRawToken);
        assertNotEquals(secondRawToken, thirdRawToken);
        assertNotEquals(first.getId(), second.getId());
        assertNotEquals(first.getId(), third.getId());
        assertNotEquals(second.getId(), third.getId());

        assertEquals(user.getId(), first.getUser().getId());
        assertEquals(user.getId(), second.getUser().getId());
        assertEquals(user.getId(), third.getUser().getId());

        // Assert: Rotation chain
        assertTrue(first.isRotated());
        assertTrue(second.isRotated());
        assertFalse(first.isActive());
        assertFalse(second.isActive());
        assertTrue(first.isRevoked());
        assertTrue(second.isRevoked());
        assertEquals(second.getId(), first.getReplacedByToken().getId());
        assertEquals(third.getId(), second.getReplacedByToken().getId());
        assertTrue(third.isActive());
        assertFalse(third.isRevoked());
        assertFalse(third.isRotated());
        assertNull(third.getReplacedByToken());

        // Assert: Family state
        assertEquals(first.getFamilyId(), second.getFamilyId());
        assertEquals(first.getFamilyId(), third.getFamilyId());
        assertTrue(findFamily(third).isActive());

        // Assert: Database counts
        assertBusinessTableCounts(1, 0, 3, 1);
    }

    @Test
    void shouldRevokeOnlyAffectedFamilyWhenRotatedTokenIsReused() throws Exception {
        createUser();
        String originalRawToken = login();
        String otherSessionRawToken = login();
        String replacementRawToken = responseToken(
                refresh(originalRawToken).andExpect(status().isOk()), "refreshToken");
        RefreshToken rotated = findToken(originalRawToken);
        assertSessionCounts(3, 2);

        assertInvalidRefreshToken(refresh(originalRawToken));

        RefreshToken reloaded = findToken(originalRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        RefreshToken otherSession = findToken(otherSessionRawToken);
        RefreshTokenFamily revokedFamily = findFamily(replacement);
        assertTrue(revokedFamily.isRevoked());
        assertTrue(replacement.isRevoked());
        assertEquals(revokedFamily.getRevokedAt(), replacement.getRevokedAt());
        assertEquals(rotated.getRevokedAt(), reloaded.getRevokedAt());
        assertEquals(replacement.getId(), reloaded.getReplacedByToken().getId());
        assertTrue(otherSession.isActive());
        assertTrue(findFamily(otherSession).isActive());

        assertInvalidRefreshToken(refresh(replacementRawToken));
        assertBusinessTableCounts(1, 0, 3, 2);
    }

    @Test
    void shouldRevokeEntireRotationChainWhenOldTokenIsReused() throws Exception {
        createUser();
        String firstRawToken = login();
        String secondRawToken = responseToken(
                refresh(firstRawToken).andExpect(status().isOk()), "refreshToken");
        String thirdRawToken = responseToken(
                refresh(secondRawToken).andExpect(status().isOk()), "refreshToken");
        Instant firstRevokedAt = findToken(firstRawToken).getRevokedAt();
        Instant secondRevokedAt = findToken(secondRawToken).getRevokedAt();

        assertInvalidRefreshToken(refresh(firstRawToken));

        RefreshToken first = findToken(firstRawToken);
        RefreshToken second = findToken(secondRawToken);
        RefreshToken third = findToken(thirdRawToken);
        RefreshTokenFamily family = findFamily(third);

        assertTrue(first.isRevoked());
        assertTrue(second.isRevoked());
        assertTrue(third.isRevoked());
        assertTrue(family.isRevoked());
        assertEquals(firstRevokedAt, first.getRevokedAt());
        assertEquals(secondRevokedAt, second.getRevokedAt());
        assertEquals(family.getRevokedAt(), third.getRevokedAt());
        assertEquals(second.getId(), first.getReplacedByToken().getId());
        assertEquals(third.getId(), second.getReplacedByToken().getId());
        assertNull(third.getReplacedByToken());
        assertTrue(tokenRepository.findAllByFamily_IdAndRevokedAtIsNull(family.getId()).isEmpty());
        assertBusinessTableCounts(1, 0, 3, 1);
    }

    @Test
    void shouldDetectReuseOfExpiredRotatedToken() throws Exception {
        createUser();
        String originalRawToken = login();
        String replacementRawToken = responseToken(
                refresh(originalRawToken).andExpect(status().isOk()), "refreshToken");
        RefreshToken original = findToken(originalRawToken);
        assertEquals(1, jdbcTemplate.update("""
                UPDATE public.refresh_tokens
                SET created_at = TIMESTAMPTZ '2000-01-01 00:00:00+00',
                    expires_at = TIMESTAMPTZ '2000-01-02 00:00:00+00'
                WHERE id = ?
                """, original.getId()));
        RefreshToken expired = findToken(originalRawToken);
        assertTrue(expired.isExpired());
        assertTrue(expired.isRotated());

        assertInvalidRefreshToken(refresh(originalRawToken));

        RefreshToken reloaded = findToken(originalRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        assertTrue(reloaded.isRevoked());
        assertTrue(replacement.isRevoked());
        assertTrue(findFamily(replacement).isRevoked());
        assertEquals(replacement.getId(), reloaded.getReplacedByToken().getId());
        assertNull(replacement.getReplacedByToken());
        assertEquals(expired.getRevokedAt(), reloaded.getRevokedAt());
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldRejectRepeatedReuseWithoutChangingRevocationState() throws Exception {
        createUser();
        String originalRawToken = login();
        String replacementRawToken = responseToken(
                refresh(originalRawToken).andExpect(status().isOk()), "refreshToken");
        assertInvalidRefreshToken(refresh(originalRawToken));
        RefreshToken original = findToken(originalRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        Instant originalRevokedAt = original.getRevokedAt();
        Instant replacementRevokedAt = replacement.getRevokedAt();
        Instant familyRevokedAt = findFamily(replacement).getRevokedAt();

        assertInvalidRefreshToken(refresh(originalRawToken));
        assertInvalidRefreshToken(refresh(originalRawToken));

        RefreshToken reloadedOriginal = findToken(originalRawToken);
        RefreshToken reloadedReplacement = findToken(replacementRawToken);
        RefreshTokenFamily family = findFamily(reloadedReplacement);
        assertTrue(reloadedOriginal.isRevoked());
        assertTrue(reloadedReplacement.isRevoked());
        assertTrue(family.isRevoked());
        assertEquals(originalRevokedAt, reloadedOriginal.getRevokedAt());
        assertEquals(replacementRevokedAt, reloadedReplacement.getRevokedAt());
        assertEquals(familyRevokedAt, family.getRevokedAt());
        assertEquals(reloadedReplacement.getId(), reloadedOriginal.getReplacedByToken().getId());
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldAllowOtherSessionToRefreshAfterReuseDetection() throws Exception {
        User user = createUser();
        String firstRawToken = login();
        String thirdRawToken = login();
        RefreshToken third = findToken(thirdRawToken);
        String secondRawToken = responseToken(
                refresh(firstRawToken).andExpect(status().isOk()), "refreshToken");
        assertInvalidRefreshToken(refresh(firstRawToken));

        ResultActions response = refresh(thirdRawToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));

        String accessToken = responseToken(response, "accessToken");
        String fourthRawToken = responseToken(response, "refreshToken");
        assertTrue(jwtService.validateToken(accessToken));
        assertEquals(user.getId().toString(), jwtService.extractClaims(accessToken).getSubject());

        RefreshToken first = findToken(firstRawToken);
        RefreshToken second = findToken(secondRawToken);
        RefreshToken reloadedThird = findToken(thirdRawToken);
        RefreshToken fourth = findToken(fourthRawToken);
        assertTrue(reloadedThird.isRevoked());
        assertTrue(reloadedThird.isRotated());
        assertEquals(fourth.getId(), reloadedThird.getReplacedByToken().getId());
        assertTrue(fourth.isActive());
        assertEquals(third.getFamilyId(), fourth.getFamilyId());
        assertTrue(findFamily(fourth).isActive());
        assertTrue(findFamily(first).isRevoked());
        assertTrue(first.isRevoked());
        assertTrue(second.isRevoked());
        assertBusinessTableCounts(1, 0, 4, 2);
    }

    @Test
    void shouldRejectUnknownRefreshToken() throws Exception {
        createUser();
        String rawToken = login();
        RefreshToken original = findToken(rawToken);
        RefreshTokenFamily originalFamily = findFamily(original);

        assertInvalidRefreshToken(refresh("unknown-refresh-token"));

        RefreshToken reloaded = findToken(rawToken);
        RefreshTokenFamily reloadedFamily = findFamily(reloaded);
        assertEquals(original.getId(), reloaded.getId());
        assertEquals(originalFamily.getId(), reloadedFamily.getId());
        assertTrue(reloaded.isActive());
        assertTrue(reloadedFamily.isActive());
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldRejectBlankRefreshToken() throws Exception {
        refresh("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("must not be blank"))
                .andExpect(jsonPath("$.data").value(nullValue()));

        assertBusinessTableCounts(0, 0, 0, 0);
    }

    @Test
    void shouldRejectExpiredRefreshToken() throws Exception {
        createUser();
        String rawToken = login();
        RefreshToken original = findToken(rawToken);
        assertEquals(1, jdbcTemplate.update("""
                UPDATE public.refresh_tokens
                SET created_at = TIMESTAMPTZ '2000-01-01 00:00:00+00',
                    expires_at = TIMESTAMPTZ '2000-01-02 00:00:00+00'
                WHERE id = ?
                """, original.getId()));

        assertInvalidRefreshToken(refresh(rawToken));

        RefreshToken expired = findToken(rawToken);
        assertTrue(expired.isExpired());
        assertNull(expired.getRevokedAt());
        assertNull(expired.getReplacedByToken());
        assertTrue(findFamily(expired).isActive());
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldRejectIndividuallyRevokedRefreshToken() throws Exception {
        createUser();
        String rawToken = login();
        RefreshToken original = findToken(rawToken);
        original.revoke();
        tokenRepository.saveAndFlush(original);
        Instant revokedAt = findToken(rawToken).getRevokedAt();

        assertInvalidRefreshToken(refresh(rawToken));

        RefreshToken reloaded = findToken(rawToken);
        assertTrue(reloaded.isRevoked());
        assertEquals(revokedAt, reloaded.getRevokedAt());
        assertNull(reloaded.getReplacedByToken());
        assertTrue(findFamily(reloaded).isActive());
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldRejectRefreshTokenForLockedUser() throws Exception {
        User user = createUser();
        String rawToken = login();
        ReflectionTestUtils.setField(user, "status", UserStatus.LOCKED);
        userRepository.saveAndFlush(user);

        assertInvalidRefreshToken(refresh(rawToken));

        RefreshToken reloaded = findToken(rawToken);
        assertTrue(reloaded.isActive());
        assertTrue(findFamily(reloaded).isActive());
        assertEquals(UserStatus.LOCKED, userRepository.findById(user.getId()).orElseThrow().getStatus());
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldRevokeSessionOnLogout() throws Exception {
        createUser();
        String originalRawToken = login();
        String replacementRawToken = responseToken(
                refresh(originalRawToken).andExpect(status().isOk()), "refreshToken");
        Instant originalRevokedAt = findToken(originalRawToken).getRevokedAt();

        logout(replacementRawToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data").value(nullValue()));

        RefreshToken replacement = findToken(replacementRawToken);
        assertTrue(replacement.isRevoked());
        assertTrue(findFamily(replacement).isRevoked());
        assertEquals(originalRevokedAt, findToken(originalRawToken).getRevokedAt());
        assertInvalidRefreshToken(refresh(replacementRawToken));
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldLogoutUsingRotatedRefreshToken() throws Exception {
        createUser();
        String originalRawToken = login();
        String replacementRawToken = responseToken(
                refresh(originalRawToken).andExpect(status().isOk()), "refreshToken");
        Instant originalRevokedAt = findToken(originalRawToken).getRevokedAt();

        assertSuccessfulLogout(logout(originalRawToken));

        RefreshToken original = findToken(originalRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        RefreshTokenFamily family = findFamily(replacement);
        assertTrue(original.isRevoked());
        assertTrue(replacement.isRevoked());
        assertTrue(family.isRevoked());
        assertEquals(originalRevokedAt, original.getRevokedAt());
        assertEquals(family.getRevokedAt(), replacement.getRevokedAt());
        assertEquals(replacement.getId(), original.getReplacedByToken().getId());
        assertInvalidRefreshToken(refresh(replacementRawToken));
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldLogoutUsingExpiredRefreshToken() throws Exception {
        createUser();
        String rawToken = login();
        RefreshToken original = findToken(rawToken);
        assertEquals(1, jdbcTemplate.update("""
                UPDATE public.refresh_tokens
                SET created_at = TIMESTAMPTZ '2000-01-01 00:00:00+00',
                    expires_at = TIMESTAMPTZ '2000-01-02 00:00:00+00'
                WHERE id = ?
                """, original.getId()));
        RefreshToken expired = findToken(rawToken);
        assertTrue(expired.isExpired());
        assertFalse(expired.isRevoked());
        assertTrue(findFamily(expired).isActive());

        assertSuccessfulLogout(logout(rawToken));

        RefreshToken reloaded = findToken(rawToken);
        RefreshTokenFamily family = findFamily(reloaded);
        assertTrue(reloaded.isExpired());
        assertTrue(reloaded.isRevoked());
        assertTrue(family.isRevoked());
        assertEquals(family.getRevokedAt(), reloaded.getRevokedAt());
        assertNull(reloaded.getReplacedByToken());
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldLogoutOnlyAffectedSession() throws Exception {
        User user = createUser();
        String firstRawToken = login();
        String secondRawToken = login();
        var firstFamilyId = findToken(firstRawToken).getFamilyId();
        var secondFamilyId = findToken(secondRawToken).getFamilyId();
        assertNotEquals(firstFamilyId, secondFamilyId);

        assertSuccessfulLogout(logout(firstRawToken));

        assertTrue(findToken(firstRawToken).isRevoked());
        assertTrue(familyRepository.findById(firstFamilyId).orElseThrow().isRevoked());
        assertTrue(findToken(secondRawToken).isActive());
        assertTrue(familyRepository.findById(secondFamilyId).orElseThrow().isActive());
        assertInvalidRefreshToken(refresh(firstRawToken));
        assertBusinessTableCounts(1, 0, 2, 2);

        ResultActions response = refresh(secondRawToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));
        String accessToken = responseToken(response, "accessToken");
        String replacementRawToken = responseToken(response, "refreshToken");
        assertTrue(jwtService.validateToken(accessToken));
        assertEquals(user.getId().toString(), jwtService.extractClaims(accessToken).getSubject());

        RefreshToken second = findToken(secondRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        assertTrue(second.isRotated());
        assertEquals(replacement.getId(), second.getReplacedByToken().getId());
        assertTrue(replacement.isActive());
        assertEquals(secondFamilyId, replacement.getFamilyId());
        assertTrue(findFamily(replacement).isActive());
        assertTrue(familyRepository.findById(firstFamilyId).orElseThrow().isRevoked());
        assertBusinessTableCounts(1, 0, 3, 2);
    }

    @Test
    void shouldLogoutIdempotently() throws Exception {
        createUser();
        String originalRawToken = login();
        String replacementRawToken = responseToken(
                refresh(originalRawToken).andExpect(status().isOk()), "refreshToken");
        assertSuccessfulLogout(logout(replacementRawToken));

        RefreshToken original = findToken(originalRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        RefreshTokenFamily family = findFamily(replacement);
        assertTrue(original.isRevoked());
        assertTrue(replacement.isRevoked());
        assertTrue(family.isRevoked());

        assertSuccessfulLogout(logout(replacementRawToken));
        assertSuccessfulLogout(logout(originalRawToken));

        RefreshToken reloadedOriginal = findToken(originalRawToken);
        RefreshToken reloadedReplacement = findToken(replacementRawToken);
        RefreshTokenFamily reloadedFamily = findFamily(reloadedReplacement);
        assertTrue(reloadedOriginal.isRevoked());
        assertTrue(reloadedReplacement.isRevoked());
        assertTrue(reloadedFamily.isRevoked());
        assertEquals(original.getRevokedAt(), reloadedOriginal.getRevokedAt());
        assertEquals(replacement.getRevokedAt(), reloadedReplacement.getRevokedAt());
        assertEquals(family.getRevokedAt(), reloadedFamily.getRevokedAt());
        assertEquals(reloadedReplacement.getId(), reloadedOriginal.getReplacedByToken().getId());
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldReturnSuccessForUnknownRefreshToken() throws Exception {
        createUser();
        String rawToken = login();
        RefreshToken original = findToken(rawToken);
        RefreshTokenFamily originalFamily = findFamily(original);

        assertSuccessfulLogout(logout("unknown-refresh-token"));

        RefreshToken reloaded = findToken(rawToken);
        RefreshTokenFamily reloadedFamily = findFamily(reloaded);
        assertEquals(original.getId(), reloaded.getId());
        assertEquals(originalFamily.getId(), reloadedFamily.getId());
        assertTrue(reloaded.isActive());
        assertTrue(reloadedFamily.isActive());
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldRejectBlankLogoutToken() throws Exception {
        logout("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("must not be blank"))
                .andExpect(jsonPath("$.data").value(nullValue()));

        assertBusinessTableCounts(0, 0, 0, 0);
    }
    @Test
    void shouldRollbackRotationWhenTokenUpdateFails() throws Exception {
        createUser();
        String rawToken = login();
        RefreshToken original = findToken(rawToken);
        RefreshTokenFamily originalFamily = findFamily(original);
        assertBusinessTableCounts(1, 0, 1, 1);

        try {
            enableRotationFailure();
            DataIntegrityViolationException failure = assertThrows(DataIntegrityViolationException.class,
                    () -> refreshTokenTransactionService.executeRefresh(rawToken));
            SQLException cause = assertInstanceOf(SQLException.class, failure.getMostSpecificCause());
            assertEquals("23514", cause.getSQLState());
            assertTrue(cause.getMessage().contains("Simulated token rotation failure"), cause::getMessage);

            RefreshToken reloaded = findToken(rawToken);
            RefreshTokenFamily family = findFamily(reloaded);
            assertEquals(original.getId(), reloaded.getId());
            assertEquals(original.getTokenHash(), reloaded.getTokenHash());
            assertEquals(original.getExpiresAt(), reloaded.getExpiresAt());
            assertTrue(reloaded.isActive());
            assertNull(reloaded.getRevokedAt());
            assertNull(reloaded.getReplacedByToken());
            assertEquals(originalFamily.getId(), family.getId());
            assertTrue(family.isActive());
            assertNull(family.getRevokedAt());
            assertBusinessTableCounts(1, 0, 1, 1);
        } finally {
            disableRotationFailure();
        }

        String replacementRawToken = responseToken(refresh(rawToken).andExpect(status().isOk()), "refreshToken");
        RefreshToken rotated = findToken(rawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        assertTrue(rotated.isRotated());
        assertEquals(replacement.getId(), rotated.getReplacedByToken().getId());
        assertEquals(originalFamily.getId(), replacement.getFamilyId());
        assertTrue(replacement.isActive());
        assertBusinessTableCounts(1, 0, 2, 1);
    }

    @Test
    void shouldCommitFamilyRevocationBeforeReturningUnauthorized() throws Exception {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        createUser();
        String originalRawToken = login();
        String replacementRawToken = responseToken(
                refresh(originalRawToken).andExpect(status().isOk()), "refreshToken");
        RefreshToken rotated = findToken(originalRawToken);
        RefreshToken replacement = findToken(replacementRawToken);
        assertTrue(rotated.isRotated());
        assertTrue(replacement.isActive());
        assertTrue(findFamily(replacement).isActive());

        assertInvalidRefreshToken(refresh(originalRawToken));

        Boolean familyRevoked = jdbcTemplate.queryForObject("""
                SELECT revoked_at IS NOT NULL
                FROM public.refresh_token_families
                WHERE id = ?
                """, Boolean.class, replacement.getFamilyId());
        assertEquals(Boolean.TRUE, familyRevoked);

        Long nonRevokedTokens = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM public.refresh_tokens
                WHERE family_id = ?
                  AND revoked_at IS NULL
                """, Long.class, replacement.getFamilyId());
        assertEquals(0L, nonRevokedTokens);

        Boolean revocationTimestampMatches = jdbcTemplate.queryForObject("""
                SELECT t.revoked_at = f.revoked_at
                FROM public.refresh_tokens t
                JOIN public.refresh_token_families f ON t.family_id = f.id
                WHERE t.id = ?
                """, Boolean.class, replacement.getId());
        assertEquals(Boolean.TRUE, revocationTimestampMatches);

        RefreshToken reloadedOriginal = findToken(originalRawToken);
        RefreshToken reloadedReplacement = findToken(replacementRawToken);
        RefreshTokenFamily family = findFamily(reloadedReplacement);
        assertTrue(family.isRevoked());
        assertTrue(reloadedReplacement.isRevoked());
        assertEquals(family.getRevokedAt(), reloadedReplacement.getRevokedAt());
        assertEquals(rotated.getRevokedAt(), reloadedOriginal.getRevokedAt());
        assertEquals(replacement.getId(), reloadedOriginal.getReplacedByToken().getId());
        assertInvalidRefreshToken(refresh(replacementRawToken));
        assertBusinessTableCounts(1, 0, 2, 1);
    }
    private ResultActions assertSuccessfulLogout(ResultActions response) throws Exception {
        return response.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    private User createUser() {
        User user = new User(EMAIL, "0912345678");
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        return userRepository.saveAndFlush(user);
    }

    private String login() throws Exception {
        ResultActions response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(EMAIL, PASSWORD))))
                .andExpect(status().isOk());
        return responseToken(response, "refreshToken");
    }

    private ResultActions refresh(String rawToken) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RefreshTokenRequest(rawToken))));
    }

    private ResultActions logout(String rawToken) throws Exception {
        return mockMvc.perform(post("/api/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LogoutRequest(rawToken))));
    }

    private void assertInvalidRefreshToken(ResultActions response) throws Exception {
        response.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid refresh token"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    private String responseToken(ResultActions response, String fieldName) throws Exception {
        String body = response.andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(body).path("data").path(fieldName).asString("");
        assertFalse(token.isBlank(), () -> "Expected a non-blank data." + fieldName);
        return token;
    }

    private RefreshToken findToken(String rawToken) throws NoSuchAlgorithmException {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
        return tokenRepository.findByTokenHash(HexFormat.of().formatHex(hash)).orElseThrow();
    }

    private RefreshTokenFamily findFamily(RefreshToken token) {
        return familyRepository.findById(token.getFamilyId()).orElseThrow();
    }

    private void assertSessionCounts(long tokens, long families) {
        assertEquals(tokens, tokenRepository.count());
        assertEquals(families, familyRepository.count());
    }

    private void assertBusinessTableCounts(
            long users,
            long wallets,
            long tokens,
            long families) {

        assertEquals(users, userRepository.count(), "User count");
        assertEquals(wallets, walletRepository.count(), "Wallet count");
        assertEquals(tokens, tokenRepository.count(), "Refresh token count");
        assertEquals(families, familyRepository.count(), "Family count");
    }
    private void enableRotationFailure() {
        jdbcTemplate.execute("""
            CREATE OR REPLACE FUNCTION
                public.test_fail_token_rotation()
            RETURNS TRIGGER AS $$
            BEGIN
                IF OLD.replaced_by_token_id IS NULL
                   AND NEW.replaced_by_token_id IS NOT NULL
                THEN
                    IF NOT EXISTS (
                        SELECT 1
                        FROM public.refresh_tokens
                        WHERE id = NEW.replaced_by_token_id
                    ) THEN
                        RAISE EXCEPTION
                            'Replacement token was not inserted'
                            USING ERRCODE = 'P0001';
                    END IF;

                    RAISE EXCEPTION
                        'Simulated token rotation failure'
                        USING ERRCODE = '23514';
                END IF;

                RETURN NEW;
            END;
            $$ LANGUAGE plpgsql
            """);

        jdbcTemplate.execute("""
            CREATE TRIGGER test_token_rotation_failure
            BEFORE UPDATE ON public.refresh_tokens
            FOR EACH ROW
            EXECUTE FUNCTION public.test_fail_token_rotation()
            """);
    }
    private void disableRotationFailure() {
        jdbcTemplate.execute("""
            DROP TRIGGER IF EXISTS
                test_token_rotation_failure
            ON public.refresh_tokens
            """);

        jdbcTemplate.execute("""
            DROP FUNCTION IF EXISTS
                public.test_fail_token_rotation()
            """);
    }
}
