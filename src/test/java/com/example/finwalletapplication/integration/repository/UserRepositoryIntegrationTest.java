package com.example.finwalletapplication.integration.repository;

import com.example.finwalletapplication.integration.AbstractIntegrationTest;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class UserRepositoryIntegrationTest extends AbstractIntegrationTest {
    private static final String EMAIL = "user@example.com";
    private static final String PHONE_NUMBER = "0912345678";

    @Autowired
    private UserRepository userRepository;

    @Test
    void shouldSaveUser() {
        User saved = userRepository.saveAndFlush(new User(EMAIL, PHONE_NUMBER));

        assertNotNull(saved.getId());
        User reloaded = userRepository.findById(saved.getId()).orElseThrow();
        assertEquals(EMAIL, reloaded.getEmail());
        assertEquals(PHONE_NUMBER, reloaded.getPhoneNumber());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
    }

    @Test
    void shouldFindUserByEmail() {
        User saved = userRepository.saveAndFlush(new User(EMAIL, PHONE_NUMBER));
        userRepository.saveAndFlush(new User("other@example.com", "0987654321"));

        User found = userRepository.findByEmail(EMAIL).orElseThrow();

        assertEquals(saved.getId(), found.getId());
        assertEquals(EMAIL, found.getEmail());
    }

    @Test
    void shouldReturnEmptyWhenEmailNotFound() {
        userRepository.saveAndFlush(new User(EMAIL, PHONE_NUMBER));

        assertEquals(Optional.empty(), userRepository.findByEmail("missing@example.com"));
    }

    @Test
    void shouldCheckEmailExists() {
        userRepository.saveAndFlush(new User(EMAIL, PHONE_NUMBER));

        assertTrue(userRepository.existsByEmail(EMAIL));
        assertFalse(userRepository.existsByEmail("missing@example.com"));
    }

    @Test
    void shouldCheckPhoneNumberExists() {
        userRepository.saveAndFlush(new User(EMAIL, PHONE_NUMBER));

        assertTrue(userRepository.existsByPhoneNumber(PHONE_NUMBER));
        assertFalse(userRepository.existsByPhoneNumber("0987654321"));
    }

    @Test
    void shouldRejectDuplicateEmail() {
        userRepository.saveAndFlush(new User(EMAIL, PHONE_NUMBER));

        assertThrows(DataIntegrityViolationException.class,
                () -> userRepository.saveAndFlush(new User(EMAIL, "0987654321")));
        assertEquals(1L, userRepository.count());
    }

    @Test
    void shouldRejectDuplicatePhoneNumber() {
        userRepository.saveAndFlush(new User(EMAIL, PHONE_NUMBER));

        assertThrows(DataIntegrityViolationException.class,
                () -> userRepository.saveAndFlush(new User("other@example.com", PHONE_NUMBER)));
        assertEquals(1L, userRepository.count());
    }

    @Test
    void shouldPersistDefaultRoleAndStatus() {
        User saved = userRepository.saveAndFlush(new User(EMAIL, PHONE_NUMBER));

        String role = jdbcTemplate.queryForObject(
                "SELECT role FROM public.users WHERE id = ?", String.class, saved.getId());
        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM public.users WHERE id = ?", String.class, saved.getId());

        assertEquals(UserRole.CUSTOMER.name(), role);
        assertEquals(UserStatus.ACTIVE.name(), status);
    }
}
