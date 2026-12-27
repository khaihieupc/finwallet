package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WalletIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Test
    void shouldReturnCurrentWallet() throws Exception {
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        wallet.credit(new BigDecimal("150000.00"));
        walletRepository.saveAndFlush(wallet);

        getCurrentWallet(generateAccessToken(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Success"))
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.balance").value(150000.0))
                .andExpect(jsonPath("$.data.currency").value("VND"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.updatedAt").exists())
                .andExpect(jsonPath("$.data.version").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.user").doesNotHaveJsonPath());
    }

    @Test
    void shouldReturnOnlyAuthenticatedUserWallet() throws Exception {
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        User otherOwner = createUser("other@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        Wallet otherWallet = createWallet(otherOwner);
        wallet.credit(new BigDecimal("150000.00"));
        otherWallet.credit(new BigDecimal("250000.00"));
        walletRepository.saveAndFlush(wallet);
        walletRepository.saveAndFlush(otherWallet);
        assertNotEquals(wallet.getId(), otherWallet.getId());

        getCurrentWallet(generateAccessToken(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.balance").value(150000.0));
        getCurrentWallet(generateAccessToken(otherOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(otherWallet.getId().toString()))
                .andExpect(jsonPath("$.data.balance").value(250000.0));
    }

    @Test
    void shouldAllowAdminToReadOwnWallet() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        Wallet wallet = createWallet(admin);

        getCurrentWallet(generateAccessToken(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()));
    }

    @Test
    void shouldReturnLockedWallet() throws Exception {
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);

        getCurrentWallet(generateAccessToken(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.status").value("LOCKED"));
    }

    @Test
    void shouldReturnNotFoundWhenUserHasNoWallet() throws Exception {
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        User otherOwner = createUser("other@example.com", "0987654321", UserRole.CUSTOMER);
        createWallet(otherOwner);

        assertWalletNotFound(getCurrentWallet(generateAccessToken(owner)));
    }

    @Test
    void shouldRejectLockedUserAccessingWallet() throws Exception {
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        createWallet(owner);
        String accessToken = generateAccessToken(owner);
        ReflectionTestUtils.setField(owner, "status", UserStatus.LOCKED);
        userRepository.saveAndFlush(owner);

        getCurrentWallet(accessToken)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("User account is locked"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void shouldLockActiveWallet() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);

        lockWallet(wallet.getId(), generateAccessToken(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Wallet locked successfully"))
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.balance").value(0.0))
                .andExpect(jsonPath("$.data.currency").value("VND"))
                .andExpect(jsonPath("$.data.status").value("LOCKED"))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.updatedAt").exists())
                .andExpect(jsonPath("$.data.version").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.user").doesNotHaveJsonPath());

        assertEquals(WalletStatus.LOCKED, reloadWallet(wallet.getId()).getStatus());
    }

    @Test
    void shouldUnlockLockedWallet() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);

        unlockWallet(wallet.getId(), generateAccessToken(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Wallet unlocked successfully"))
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.balance").value(0.0))
                .andExpect(jsonPath("$.data.currency").value("VND"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.updatedAt").exists())
                .andExpect(jsonPath("$.data.version").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.user").doesNotHaveJsonPath());

        assertEquals(WalletStatus.ACTIVE, reloadWallet(wallet.getId()).getStatus());
    }

    @Test
    void shouldLockAlreadyLockedWalletIdempotently() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);

        lockWallet(wallet.getId(), generateAccessToken(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Wallet locked successfully"))
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.balance").value(0.0))
                .andExpect(jsonPath("$.data.currency").value("VND"))
                .andExpect(jsonPath("$.data.status").value("LOCKED"))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.updatedAt").exists())
                .andExpect(jsonPath("$.data.version").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.user").doesNotHaveJsonPath());

        assertEquals(WalletStatus.LOCKED, reloadWallet(wallet.getId()).getStatus());
    }

    @Test
    void shouldUnlockAlreadyActiveWalletIdempotently() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);

        unlockWallet(wallet.getId(), generateAccessToken(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Wallet unlocked successfully"))
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.balance").value(0.0))
                .andExpect(jsonPath("$.data.currency").value("VND"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.updatedAt").exists())
                .andExpect(jsonPath("$.data.version").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.user").doesNotHaveJsonPath());

        assertEquals(WalletStatus.ACTIVE, reloadWallet(wallet.getId()).getStatus());
    }

    @Test
    void shouldIncrementVersionWhenWalletIsLocked() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        Wallet before = reloadWallet(wallet.getId());
        Long originalVersion = before.getVersion();

        lockWallet(wallet.getId(), generateAccessToken(admin)).andExpect(status().isOk());

        Wallet after = reloadWallet(wallet.getId());
        assertEquals(WalletStatus.LOCKED, after.getStatus());
        assertEquals(originalVersion + 1, after.getVersion());
    }

    @Test
    void shouldIncrementVersionWhenWalletIsUnlocked() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);
        Wallet before = reloadWallet(wallet.getId());
        Long originalVersion = before.getVersion();

        unlockWallet(wallet.getId(), generateAccessToken(admin)).andExpect(status().isOk());

        Wallet after = reloadWallet(wallet.getId());
        assertEquals(WalletStatus.ACTIVE, after.getStatus());
        assertEquals(originalVersion + 1, after.getVersion());
    }

    @Test
    void shouldNotIncrementVersionWhenWalletAlreadyLocked() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);
        Wallet before = reloadWallet(wallet.getId());
        Long originalVersion = before.getVersion();

        lockWallet(wallet.getId(), generateAccessToken(admin)).andExpect(status().isOk());

        Wallet after = reloadWallet(wallet.getId());
        assertEquals(WalletStatus.LOCKED, after.getStatus());
        assertEquals(originalVersion, after.getVersion());
        assertEquals(before.getUpdatedAt(), after.getUpdatedAt());
    }

    @Test
    void shouldNotIncrementVersionWhenWalletAlreadyActive() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        Wallet before = reloadWallet(wallet.getId());
        Long originalVersion = before.getVersion();

        unlockWallet(wallet.getId(), generateAccessToken(admin)).andExpect(status().isOk());

        Wallet after = reloadWallet(wallet.getId());
        assertEquals(WalletStatus.ACTIVE, after.getStatus());
        assertEquals(originalVersion, after.getVersion());
        assertEquals(before.getUpdatedAt(), after.getUpdatedAt());
    }

    @Test
    void shouldPreserveWalletDataDuringLockAndUnlock() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        wallet.credit(new BigDecimal("150000.00"));
        walletRepository.saveAndFlush(wallet);
        Wallet before = reloadWallet(wallet.getId());
        String accessToken = generateAccessToken(admin);

        lockWallet(wallet.getId(), accessToken).andExpect(status().isOk());

        Wallet locked = reloadWallet(wallet.getId());
        assertEquals(WalletStatus.LOCKED, locked.getStatus());
        assertEquals(before.getVersion() + 1, locked.getVersion());
        assertPreservedWalletData(before, locked);

        unlockWallet(wallet.getId(), accessToken).andExpect(status().isOk());

        Wallet unlocked = reloadWallet(wallet.getId());
        assertEquals(WalletStatus.ACTIVE, unlocked.getStatus());
        assertEquals(before.getVersion() + 2, unlocked.getVersion());
        assertPreservedWalletData(before, unlocked);
    }

    @Test
    void shouldNotChangeOtherWalletsWhenLockingWallet() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        User otherOwner = createUser("other@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet target = new Wallet(owner);
        target.credit(new BigDecimal("150000.00"));
        walletRepository.saveAndFlush(target);
        Wallet other = new Wallet(otherOwner);
        other.credit(new BigDecimal("250000.00"));
        walletRepository.saveAndFlush(other);
        Wallet targetBefore = reloadWallet(target.getId());
        Wallet before = reloadWallet(other.getId());
        assertEquals(0L, targetBefore.getVersion());
        assertEquals(0L, before.getVersion());

        lockWallet(target.getId(), generateAccessToken(admin)).andExpect(status().isOk());

        Wallet locked = reloadWallet(target.getId());
        assertEquals(WalletStatus.LOCKED, locked.getStatus());
        assertEquals(1L, locked.getVersion());
        assertPreservedWalletData(targetBefore, locked);
        Wallet after = reloadWallet(other.getId());
        assertEquals(WalletStatus.ACTIVE, after.getStatus());
        assertEquals(before.getVersion(), after.getVersion());
        assertEquals(before.getUpdatedAt(), after.getUpdatedAt());
        assertPreservedWalletData(before, after);
    }

    @Test
    void shouldReturnNotFoundWhenLockingUnknownWallet() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        Wallet before = reloadWallet(wallet.getId());

        assertWalletNotFound(lockWallet(UUID.randomUUID(), generateAccessToken(admin)));

        Wallet after = reloadWallet(wallet.getId());
        assertPreservedWalletData(before, after);
        assertEquals(before.getStatus(), after.getStatus());
        assertEquals(before.getVersion(), after.getVersion());
        assertEquals(1L, walletRepository.count());
    }

    @Test
    void shouldReturnNotFoundWhenUnlockingUnknownWallet() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        Wallet before = reloadWallet(wallet.getId());

        assertWalletNotFound(unlockWallet(UUID.randomUUID(), generateAccessToken(admin)));

        Wallet after = reloadWallet(wallet.getId());
        assertPreservedWalletData(before, after);
        assertEquals(before.getStatus(), after.getStatus());
        assertEquals(before.getVersion(), after.getVersion());
        assertEquals(1L, walletRepository.count());
    }

    @Test
    void shouldRejectInvalidWalletId() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);

        mockMvc.perform(patch("/api/admin/wallets/{walletId}/lock", "invalid-uuid")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + generateAccessToken(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid wallet ID"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
        assertEquals(0L, walletRepository.count());
    }

    @Test
    void shouldRejectLockedAdminModifyingWallet() throws Exception {
        User admin = createUser("admin@example.com", "0901234567", UserRole.ADMIN);
        User owner = createUser("owner@example.com", "0912345678", UserRole.CUSTOMER);
        Wallet wallet = createWallet(owner);
        wallet.credit(new BigDecimal("150000.00"));
        walletRepository.saveAndFlush(wallet);
        Wallet before = reloadWallet(wallet.getId());
        String accessToken = generateAccessToken(admin);
        ReflectionTestUtils.setField(admin, "status", UserStatus.LOCKED);
        userRepository.saveAndFlush(admin);

        lockWallet(wallet.getId(), accessToken)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("User account is locked"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));

        Wallet after = reloadWallet(wallet.getId());
        assertPreservedWalletData(before, after);
        assertEquals(before.getStatus(), after.getStatus());
        assertEquals(before.getVersion(), after.getVersion());
        assertEquals(before.getUpdatedAt(), after.getUpdatedAt());
    }

    private User createUser(String email, String phoneNumber, UserRole role) {
        User user = new User(email, phoneNumber);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        ReflectionTestUtils.setField(user, "role", role);
        return userRepository.saveAndFlush(user);
    }

    private Wallet createWallet(User user) {
        return walletRepository.saveAndFlush(new Wallet(user));
    }

    private String generateAccessToken(User user) {
        return jwtService.generateAccessToken(user);
    }

    private ResultActions getCurrentWallet(String accessToken) throws Exception {
        return mockMvc.perform(get("/api/wallets/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private ResultActions lockWallet(UUID walletId, String accessToken) throws Exception {
        return mockMvc.perform(patch("/api/admin/wallets/{walletId}/lock", walletId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private ResultActions unlockWallet(UUID walletId, String accessToken) throws Exception {
        return mockMvc.perform(patch("/api/admin/wallets/{walletId}/unlock", walletId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private Wallet reloadWallet(UUID walletId) {
        return walletRepository.findById(walletId).orElseThrow();
    }

    private void assertWalletNotFound(ResultActions response) throws Exception {
        response.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Wallet not found"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
    }

    private void assertPreservedWalletData(Wallet before, Wallet after) {
        assertEquals(before.getId(), after.getId());
        assertEquals(before.getUser().getId(), after.getUser().getId());
        assertEquals(before.getBalance(), after.getBalance());
        assertEquals(before.getCurrency(), after.getCurrency());
        assertEquals(before.getCreatedAt(), after.getCreatedAt());
    }
}
