    package com.example.finwalletapplication.integration.repository;

    import com.example.finwalletapplication.auth.entity.RefreshToken;
    import com.example.finwalletapplication.auth.entity.RefreshTokenFamily;
    import com.example.finwalletapplication.auth.repository.RefreshTokenFamilyRepository;
    import com.example.finwalletapplication.auth.repository.RefreshTokenRepository;
    import com.example.finwalletapplication.integration.AbstractIntegrationTest;
    import com.example.finwalletapplication.user.entity.User;
    import com.example.finwalletapplication.user.repository.UserRepository;
    import org.junit.jupiter.api.Test;
    import org.springframework.beans.factory.annotation.Autowired;
    import org.springframework.dao.DataIntegrityViolationException;

    import java.sql.SQLException;
    import java.time.Instant;
    import java.time.temporal.ChronoUnit;
    import java.util.Arrays;
    import java.util.List;
    import java.util.Set;
    import java.util.UUID;
    import java.util.stream.Collectors;

    import static org.junit.jupiter.api.Assertions.assertEquals;
    import static org.junit.jupiter.api.Assertions.assertFalse;
    import static org.junit.jupiter.api.Assertions.assertInstanceOf;
    import static org.junit.jupiter.api.Assertions.assertNotNull;
    import static org.junit.jupiter.api.Assertions.assertNull;
    import static org.junit.jupiter.api.Assertions.assertThrows;
    import static org.junit.jupiter.api.Assertions.assertTrue;

    public class RefreshTokenRepositoryIntegrationTest extends AbstractIntegrationTest {
        @Autowired
        private UserRepository userRepository;

        @Autowired
        private RefreshTokenFamilyRepository familyRepository;

        @Autowired
        private RefreshTokenRepository refreshTokenRepository;

        @Test
        void shouldSaveRefreshToken() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            String hash = generateTokenHash();
            RefreshToken saved = createToken(user, family, hash);

            assertNotNull(saved.getId());
            RefreshToken reloaded = reload(saved);

            assertEquals(saved.getId(), reloaded.getId());
            assertEquals(user.getId(), reloaded.getUser().getId());
            assertEquals(family.getId(), reloaded.getFamilyId());
            assertEquals(hash, reloaded.getTokenHash());
            assertEquals(saved.getExpiresAt(), reloaded.getExpiresAt());
            assertNotNull(reloaded.getCreatedAt());
        }

        @Test
        void shouldPersistDefaultTokenValues() {
            User user = createUser();
            RefreshToken saved = createToken(user, createFamily(user), generateTokenHash());

            RefreshToken reloaded = reload(saved);

            assertTrue(reloaded.isActive());
            assertNull(reloaded.getRevokedAt());
            assertNull(reloaded.getReplacedByToken());
        }

        @Test
        void shouldPersistRevokedToken() {
            User user = createUser();
            RefreshToken revoked = createRevokedToken(user, createFamily(user), generateTokenHash());

            RefreshToken reloaded = reload(revoked);

            assertTrue(reloaded.isRevoked());
            assertFalse(reloaded.isActive());
            assertNotNull(reloaded.getRevokedAt());
        }

        @Test
        void shouldPersistTokenRotation() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken original = createToken(user, family, generateTokenHash());
            RefreshToken replacement = createToken(user, family, generateTokenHash());

            original.rotate(replacement);
            refreshTokenRepository.saveAndFlush(original);

            RefreshToken reloaded = reload(original);
            RefreshToken reloadedReplacement = reload(replacement);

            assertTrue(reloaded.isRotated());
            assertTrue(reloaded.isRevoked());
            assertFalse(reloaded.isActive());
            assertNotNull(reloaded.getReplacedByToken());
            assertEquals(replacement.getId(), reloaded.getReplacedByToken().getId());
            assertTrue(reloadedReplacement.isActive());
            assertFalse(reloadedReplacement.isRotated());
            assertNull(reloadedReplacement.getReplacedByToken());
        }

        @Test
        void shouldPersistExpiredToken() {
            User user = createUser();
            RefreshToken reloaded = createExpiredToken(user, createFamily(user));

            assertEquals(Instant.parse("2000-01-02T00:00:00Z"), reloaded.getExpiresAt());
            assertTrue(reloaded.isExpired());
            assertFalse(reloaded.isActive());
            assertNull(reloaded.getRevokedAt());
        }

        @Test
        void shouldFindTokenByHash() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken expected = createToken(user, family, generateTokenHash());
            createToken(user, family, generateTokenHash());

            RefreshToken found = refreshTokenRepository.findByTokenHash(expected.getTokenHash()).orElseThrow();

            assertEquals(expected.getId(), found.getId());
        }

        @Test
        void shouldReturnEmptyWhenTokenHashNotFound() {
            User user = createUser();
            createToken(user, createFamily(user), generateTokenHash());

            assertTrue(refreshTokenRepository.findByTokenHash(generateTokenHash()).isEmpty());
        }

        @Test
        void shouldFindAllTokensByUserId() {
            User user = createUser();
            RefreshToken first = createToken(user, createFamily(user), generateTokenHash());
            RefreshToken second = createRevokedToken(user, createFamily(user), generateTokenHash());
            User otherUser = createAnotherUser();
            createToken(otherUser, createFamily(otherUser), generateTokenHash());

            assertTokens(refreshTokenRepository.findAllByUser_Id(user.getId()), first, second);
        }

        @Test
        void shouldFindAllTokensByFamilyId() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken first = createToken(user, family, generateTokenHash());
            RefreshToken second = createRevokedToken(user, family, generateTokenHash());
            createToken(user, createFamily(user), generateTokenHash());

            assertTokens(refreshTokenRepository.findAllByFamily_Id(family.getId()), first, second);
        }

        @Test
        void shouldFindNonRevokedTokensByFamilyId() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken first = createToken(user, family, generateTokenHash());
            createRevokedToken(user, family, generateTokenHash());
            RefreshToken second = createToken(user, family, generateTokenHash());
            RefreshToken expired = createExpiredToken(user, family);
            createToken(user, createFamily(user), generateTokenHash());

            assertTokens(refreshTokenRepository.findAllByFamily_IdAndRevokedAtIsNull(family.getId()),
                    first, second, expired);
        }

        @Test
        void shouldFindFamilyIdByTokenHash() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken token = createToken(user, family, generateTokenHash());
            createToken(user, createFamily(user), generateTokenHash());

            assertEquals(family.getId(), refreshTokenRepository.findFamilyIdByTokenHash(token.getTokenHash()).orElseThrow());
        }

        @Test
        void shouldReturnEmptyWhenFamilyIdByTokenHashNotFound() {
            User user = createUser();
            createToken(user, createFamily(user), generateTokenHash());

            assertTrue(refreshTokenRepository.findFamilyIdByTokenHash(generateTokenHash()).isEmpty());
        }

        @Test
        void shouldRejectDuplicateTokenHash() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken existing = createToken(user, family, generateTokenHash());

            assertConstraintViolation("23505", () -> insertToken(user.getId(), family.getId(), existing.getTokenHash()));

            assertEquals(1L, refreshTokenRepository.count());
            assertEquals(existing.getId(), refreshTokenRepository.findByTokenHash(existing.getTokenHash()).orElseThrow().getId());
        }

        @Test
        void shouldRejectTokenForNonExistingUser() {
            RefreshTokenFamily family = createFamily(createUser());

            assertConstraintViolation("23503", () -> insertToken(UUID.randomUUID(), family.getId(), generateTokenHash()));

            assertEquals(0L, refreshTokenRepository.count());
        }

        @Test
        void shouldRejectTokenForNonExistingFamily() {
            User user = createUser();

            assertConstraintViolation("23503", () -> insertToken(user.getId(), UUID.randomUUID(), generateTokenHash()));

            assertEquals(0L, refreshTokenRepository.count());
        }

        @Test
        void shouldRejectTokenWithMismatchedFamilyOwner() {
            RefreshTokenFamily family = createFamily(createUser());
            User anotherUser = createAnotherUser();

            assertConstraintViolation("23503", () -> insertToken(anotherUser.getId(), family.getId(), generateTokenHash()));

            assertEquals(0L, refreshTokenRepository.count());
        }

        @Test
        void shouldRejectInvalidExpirationTime() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);

            assertConstraintViolation("23514", () -> jdbcTemplate.update("""
                    INSERT INTO public.refresh_tokens (user_id, family_id, token_hash, expires_at)
                    VALUES (?, ?, ?, CURRENT_TIMESTAMP)
                    """, user.getId(), family.getId(), generateTokenHash()));

            assertEquals(0L, refreshTokenRepository.count());
        }

        @Test
        void shouldRejectDuplicateReplacementToken() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken first = createToken(user, family, generateTokenHash());
            RefreshToken second = createToken(user, family, generateTokenHash());
            RefreshToken replacement = createToken(user, family, generateTokenHash());
            first.rotate(replacement);
            refreshTokenRepository.saveAndFlush(first);

            assertConstraintViolation("23505", () -> jdbcTemplate.update(
                    "UPDATE public.refresh_tokens SET replaced_by_token_id = ? WHERE id = ?",
                    replacement.getId(), second.getId()));

            assertEquals(3L, refreshTokenRepository.count());
            assertNull(reload(second).getReplacedByToken());
            assertEquals(replacement.getId(), reload(first).getReplacedByToken().getId());
        }

        @Test
        void shouldRevokeAllNonRevokedTokensInFamily() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken first = createToken(user, family, generateTokenHash());
            RefreshToken second = createToken(user, family, generateTokenHash());
            Instant revokedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);

            int updated = refreshTokenRepository.revokeAllByFamilyId(family.getId(), revokedAt);

            assertEquals(2, updated);
            RefreshToken reloadedFirst = reload(first);
            RefreshToken reloadedSecond = reload(second);
            assertEquals(revokedAt, reloadedFirst.getRevokedAt());
            assertEquals(revokedAt, reloadedSecond.getRevokedAt());
            assertTrue(reloadedFirst.isRevoked());
            assertTrue(reloadedSecond.isRevoked());

            RefreshTokenFamily reloadedFamily = familyRepository.findById(family.getId()).orElseThrow();
            assertNull(reloadedFamily.getRevokedAt());
            assertTrue(reloadedFamily.isActive());
        }

        @Test
        void shouldPreservePreviouslyRevokedTokens() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken revoked = createRevokedToken(user, family, generateTokenHash());
            RefreshToken active = createToken(user, family, generateTokenHash());
            Instant originalRevokedAt = reload(revoked).getRevokedAt();
            Instant newRevokedAt = originalRevokedAt.plusSeconds(1);

            int updated = refreshTokenRepository.revokeAllByFamilyId(family.getId(), newRevokedAt);

            assertEquals(1, updated);
            assertEquals(originalRevokedAt, reload(revoked).getRevokedAt());
            assertEquals(newRevokedAt, reload(active).getRevokedAt());
        }

        @Test
        void shouldNotRevokeTokensInAnotherFamily() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken target = createToken(user, family, generateTokenHash());
            RefreshToken other = createToken(user, createFamily(user), generateTokenHash());
            Instant revokedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);

            int updated = refreshTokenRepository.revokeAllByFamilyId(family.getId(), revokedAt);

            assertEquals(1, updated);
            assertEquals(revokedAt, reload(target).getRevokedAt());
            assertNull(reload(other).getRevokedAt());
        }

        @Test
        void shouldReturnZeroWhenNoTokensNeedRevocation() {
            User user = createUser();
            RefreshTokenFamily family = createFamily(user);
            RefreshToken revoked = createRevokedToken(user, family, generateTokenHash());
            Instant originalRevokedAt = reload(revoked).getRevokedAt();

            int updated = refreshTokenRepository.revokeAllByFamilyId(family.getId(), originalRevokedAt.plusSeconds(1));

            assertEquals(0, updated);
            assertEquals(originalRevokedAt, reload(revoked).getRevokedAt());
        }

        private User createUser() {
            return userRepository.saveAndFlush(new User("owner@example.com", "0912345678"));
        }

        private User createAnotherUser() {
            return userRepository.saveAndFlush(new User("other@example.com", "0987654321"));
        }

        private RefreshTokenFamily createFamily(User user) {
            return familyRepository.saveAndFlush(new RefreshTokenFamily(user));
        }

        private RefreshToken createToken(User user, RefreshTokenFamily family, String tokenHash) {
            Instant expiresAt = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
            return refreshTokenRepository.saveAndFlush(new RefreshToken(user, tokenHash, expiresAt, family));
        }

        private RefreshToken createRevokedToken(User user, RefreshTokenFamily family, String tokenHash) {
            RefreshToken token = createToken(user, family, tokenHash);
            token.revoke();
            return refreshTokenRepository.saveAndFlush(token);
        }

        private String generateTokenHash() {
            return (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
        }

        private RefreshToken reload(RefreshToken token) {
            return refreshTokenRepository.findById(token.getId()).orElseThrow();
        }

        private void assertTokens(List<RefreshToken> actual, RefreshToken... expected) {
            assertEquals(expected.length, actual.size());
            Set<UUID> expectedIds = Arrays.stream(expected)
                    .map(RefreshToken::getId)
                    .collect(Collectors.toSet());
            Set<UUID> actualIds = actual.stream()
                    .map(RefreshToken::getId)
                    .collect(Collectors.toSet());
            assertEquals(expectedIds, actualIds);
        }

        private RefreshToken createExpiredToken(User user, RefreshTokenFamily family) {
            String hash = generateTokenHash();
            jdbcTemplate.update("""
                    INSERT INTO public.refresh_tokens (user_id, family_id, token_hash, created_at, expires_at)
                    VALUES (?, ?, ?, TIMESTAMPTZ '2000-01-01 00:00:00+00', TIMESTAMPTZ '2000-01-02 00:00:00+00')
                    """, user.getId(), family.getId(), hash);
            return refreshTokenRepository.findByTokenHash(hash).orElseThrow();
        }

        private void insertToken(UUID userId, UUID familyId, String tokenHash) {
            jdbcTemplate.update("""
                    INSERT INTO public.refresh_tokens (user_id, family_id, token_hash, expires_at)
                    VALUES (?, ?, ?, CURRENT_TIMESTAMP + INTERVAL '1 day')
                    """, userId, familyId, tokenHash);
        }

        private void assertConstraintViolation(String expectedSqlState, Runnable operation) {
            DataIntegrityViolationException failure = assertThrows(DataIntegrityViolationException.class, operation::run);
            SQLException cause = assertInstanceOf(SQLException.class, failure.getMostSpecificCause());
            assertEquals(expectedSqlState, cause.getSQLState());
        }
    }
