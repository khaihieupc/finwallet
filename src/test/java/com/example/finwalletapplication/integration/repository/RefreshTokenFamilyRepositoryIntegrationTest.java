package com.example.finwalletapplication.integration.repository;

import com.example.finwalletapplication.auth.entity.RefreshTokenFamily;
import com.example.finwalletapplication.auth.repository.RefreshTokenFamilyRepository;
import com.example.finwalletapplication.integration.AbstractIntegrationTest;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RefreshTokenFamilyRepositoryIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenFamilyRepository familyRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldSaveRefreshTokenFamily() {
        User user = createUser();
        RefreshTokenFamily saved = createFamily(user);

        assertNotNull(saved.getId());
        RefreshTokenFamily reloaded = familyRepository.findById(saved.getId()).orElseThrow();
        assertEquals(user.getId(), reloaded.getUser().getId());
    }

    @Test
    void shouldPersistDefaultFamilyValues() {
        RefreshTokenFamily saved = createFamily(createUser());

        RefreshTokenFamily reloaded = familyRepository.findById(saved.getId()).orElseThrow();

        assertTrue(reloaded.isActive());
        assertNull(reloaded.getRevokedAt());
        assertNotNull(reloaded.getCreatedAt());
    }

    @Test
    void shouldAllowMultipleFamiliesForSameUser() {
        User user = createUser();
        RefreshTokenFamily first = createFamily(user);
        RefreshTokenFamily second = createFamily(user);

        assertNotEquals(first.getId(), second.getId());
        assertEquals(2L, familyRepository.count());
    }

    @Test
    void shouldPersistRevokedFamily() {
        RefreshTokenFamily saved = createRevokedFamily(createUser());

        RefreshTokenFamily reloaded = familyRepository.findById(saved.getId()).orElseThrow();

        assertTrue(reloaded.isRevoked());
        assertNotNull(reloaded.getRevokedAt());
    }

    @Test
    void shouldNotChangeRevokedAtWhenRevokedAgain() {
        RefreshTokenFamily saved = createRevokedFamily(createUser());
        RefreshTokenFamily reloaded = familyRepository.findById(saved.getId()).orElseThrow();
        Instant initialRevokedAt = reloaded.getRevokedAt();
        assertNotNull(initialRevokedAt);

        reloaded.revoke();
        familyRepository.saveAndFlush(reloaded);

        assertEquals(initialRevokedAt, familyRepository.findById(saved.getId()).orElseThrow().getRevokedAt());
    }

    @Test
    void shouldFindAllFamiliesByUserId() {
        User user = createUser();
        RefreshTokenFamily active = createFamily(user);
        RefreshTokenFamily revoked = createRevokedFamily(user);
        createFamily(createAnotherUser());

        List<RefreshTokenFamily> found = familyRepository.findAllByUser_Id(user.getId());

        assertEquals(Set.of(active.getId(), revoked.getId()), familyIds(found));
    }

    @Test
    void shouldReturnEmptyWhenUserHasNoFamilies() {
        User user = createUser();
        createFamily(createAnotherUser());

        assertTrue(familyRepository.findAllByUser_Id(user.getId()).isEmpty());
    }

    @Test
    void shouldFindOnlyActiveFamiliesByUserId() {
        User user = createUser();
        RefreshTokenFamily first = createFamily(user);
        createRevokedFamily(user);
        RefreshTokenFamily second = createFamily(user);
        createFamily(createAnotherUser());

        List<RefreshTokenFamily> found = familyRepository.findAllByUser_IdAndRevokedAtIsNull(user.getId());

        assertEquals(2, found.size());
        assertEquals(Set.of(first.getId(), second.getId()), familyIds(found));
    }

    @Test
    void shouldReturnEmptyWhenAllFamiliesAreRevoked() {
        User user = createUser();
        createRevokedFamily(user);
        createRevokedFamily(user);
        createFamily(createAnotherUser());

        assertTrue(familyRepository.findAllByUser_IdAndRevokedAtIsNull(user.getId()).isEmpty());
    }

    @Test
    void shouldRejectFamilyForNonExistingUser() {
        assertConstraintViolation("23503", () -> jdbcTemplate.update(
                "INSERT INTO public.refresh_token_families (user_id) VALUES (?)", UUID.randomUUID()));

        assertEquals(0L, familyRepository.count());
    }

    @Test
    void shouldRejectFamilyWithoutUser() {
        assertConstraintViolation("23502", () -> jdbcTemplate.update(
                "INSERT INTO public.refresh_token_families (user_id) VALUES (NULL)"));

        assertEquals(0L, familyRepository.count());
    }

    @Test
    void shouldDeleteFamiliesWhenUserIsDeleted() {
        User user = createUser();
        RefreshTokenFamily first = createFamily(user);
        RefreshTokenFamily second = createRevokedFamily(user);
        RefreshTokenFamily otherFamily = createFamily(createAnotherUser());

        assertEquals(1, jdbcTemplate.update("DELETE FROM public.users WHERE id = ?", user.getId()));

        assertFalse(familyRepository.existsById(first.getId()));
        assertFalse(familyRepository.existsById(second.getId()));
        assertTrue(familyRepository.existsById(otherFamily.getId()));
    }

    @Test
    void shouldFindFamilyForUpdate() {
        RefreshTokenFamily saved = createFamily(createUser());

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            RefreshTokenFamily found = familyRepository.findByIdForUpdate(saved.getId()).orElseThrow();
            assertEquals(saved.getId(), found.getId());
        });
    }

    @Test
    void shouldReturnEmptyWhenFamilyForUpdateNotFound() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                assertTrue(familyRepository.findByIdForUpdate(UUID.randomUUID()).isEmpty()));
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

    private RefreshTokenFamily createRevokedFamily(User user) {
        RefreshTokenFamily family = new RefreshTokenFamily(user);
        family.revoke();
        return familyRepository.saveAndFlush(family);
    }

    private Set<UUID> familyIds(List<RefreshTokenFamily> families) {
        return families.stream().map(RefreshTokenFamily::getId).collect(Collectors.toSet());
    }

    private void assertConstraintViolation(String expectedSqlState, Runnable insert) {
        DataIntegrityViolationException failure = assertThrows(DataIntegrityViolationException.class, insert::run);
        SQLException cause = assertInstanceOf(SQLException.class, failure.getMostSpecificCause());
        assertEquals(expectedSqlState, cause.getSQLState());
    }
}
