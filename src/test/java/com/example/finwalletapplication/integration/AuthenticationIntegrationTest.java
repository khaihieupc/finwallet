package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.auth.dto.LoginRequest;
import com.example.finwalletapplication.auth.entity.RefreshToken;
import com.example.finwalletapplication.auth.entity.RefreshTokenFamily;
import com.example.finwalletapplication.auth.repository.RefreshTokenFamilyRepository;
import com.example.finwalletapplication.auth.repository.RefreshTokenRepository;
import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.dto.RegisterUserRequest;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.user.service.UserService;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HexFormat;

import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.is;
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

public class AuthenticationIntegrationTest
        extends AbstractIntegrationTest {

    private static final String EMAIL = "user@example.com";
    private static final String PHONE_NUMBER = "0912345678";
    private static final String PASSWORD = "Password123!";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserService userService;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private RefreshTokenFamilyRepository familyRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldRegisterUserSuccessfully() throws Exception {
        ResultActions response = registerUser(EMAIL, PHONE_NUMBER, PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.id").exists())
                .andExpect(jsonPath("$.data.email").value(EMAIL))
                .andExpect(jsonPath("$.data.phoneNumber").value(PHONE_NUMBER))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andExpect(jsonPath("$.data.passwordHash").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.password").doesNotHaveJsonPath());

        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        response.andExpect(jsonPath("$.data.id").value(user.getId().toString()));
        assertEquals(EMAIL, user.getEmail());
        assertEquals(PHONE_NUMBER, user.getPhoneNumber());
        assertEquals(UserRole.CUSTOMER, user.getRole());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertBusinessTableCounts(1, 1, 0, 0);
    }

    @Test
    void shouldCreateDefaultWalletWhenRegistering() throws Exception {
        registerUser(EMAIL, PHONE_NUMBER, PASSWORD).andExpect(status().isCreated());

        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        Wallet wallet = walletRepository.findByUser_Id(user.getId()).orElseThrow();
        assertNotNull(wallet.getId());
        assertEquals(user.getId(), wallet.getUser().getId());
        assertEquals(new BigDecimal("0.00"), wallet.getBalance());
        assertEquals("VND", wallet.getCurrency());
        assertEquals(WalletStatus.ACTIVE, wallet.getStatus());
        assertEquals(0L, wallet.getVersion());
        assertNotNull(wallet.getCreatedAt());
        assertNotNull(wallet.getUpdatedAt());
        assertBusinessTableCounts(1, 1, 0, 0);
    }

    @Test
    void shouldStoreEncodedPassword() throws Exception {
        registerUser(EMAIL, PHONE_NUMBER, PASSWORD).andExpect(status().isCreated());

        User user = userRepository.findByEmail(EMAIL).orElseThrow();
        String passwordHash = user.getPasswordHash();
        assertNotNull(passwordHash);
        assertNotEquals(PASSWORD, passwordHash);
        assertTrue(passwordEncoder.matches(PASSWORD, passwordHash));
        assertFalse(passwordEncoder.matches("Password456!", passwordHash));
        assertBusinessTableCounts(1, 1, 0, 0);
    }

    @Test
    void shouldRejectDuplicateEmail() throws Exception {
        User existing = createUser(EMAIL, PHONE_NUMBER, PASSWORD);
        String newPhoneNumber = "0987654321";

        assertRejectedRegistration(registerUser(EMAIL, newPhoneNumber, "Password456!"));

        assertUnchangedUser(existing);
        assertFalse(userRepository.existsByPhoneNumber(newPhoneNumber));
        assertBusinessTableCounts(1, 0, 0, 0);
    }

    @Test
    void shouldRejectDuplicatePhoneNumber() throws Exception {
        User existing = createUser(EMAIL, PHONE_NUMBER, PASSWORD);
        String newEmail = "other@example.com";

        assertRejectedRegistration(registerUser(newEmail, PHONE_NUMBER, "Password456!"));

        assertUnchangedUser(existing);
        assertFalse(userRepository.existsByEmail(newEmail));
        assertBusinessTableCounts(1, 0, 0, 0);
    }

    @Test
    void shouldRejectInvalidEmail() throws Exception {
        assertRejectedRegistration(registerUser("invalid-email", PHONE_NUMBER, PASSWORD))
                .andExpect(jsonPath("$.message").value("must be a well-formed email address"));

        assertBusinessTableCounts(0, 0, 0, 0);
    }

    @Test
    void shouldRejectBlankPhoneNumber() throws Exception {
        assertRejectedRegistration(registerUser(EMAIL, "", PASSWORD))
                .andExpect(jsonPath("$.message").value("must not be blank"));

        assertBusinessTableCounts(0, 0, 0, 0);
    }

    @Test
    void shouldRejectBlankPassword() throws Exception {
        assertRejectedRegistration(registerUser(EMAIL, PHONE_NUMBER, ""))
                .andExpect(jsonPath("$.message").value(
                        anyOf(is("must not be blank"), is("size must be between 8 and 72"))));

        assertBusinessTableCounts(0, 0, 0, 0);
    }

    @Test
    void shouldRollbackUserWhenWalletCreationFails() {
        assertBusinessTableCounts(0, 0, 0, 0);

        try {
            enableWalletInsertFailure();

            DataIntegrityViolationException exception = assertThrows(DataIntegrityViolationException.class,
                    () -> userService.register(EMAIL, PHONE_NUMBER, PASSWORD));
            SQLException cause = assertInstanceOf(SQLException.class, exception.getMostSpecificCause());
            assertEquals("23514", cause.getSQLState());
            assertTrue(cause.getMessage().contains("Simulated wallet insert failure"), cause::getMessage);

            assertFalse(userRepository.existsByEmail(EMAIL));
            assertFalse(userRepository.existsByPhoneNumber(PHONE_NUMBER));
            assertBusinessTableCounts(0, 0, 0, 0);
        } finally {
            disableWalletInsertFailure();
        }
    }

    @Test
    void shouldLoginSuccessfully() throws Exception {
        createUser(EMAIL, PHONE_NUMBER, PASSWORD);

        ResultActions response = loginUser(EMAIL, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").value(900))
                .andExpect(jsonPath("$.data.refreshTokenExpiresIn").value(604800))
                .andExpect(jsonPath("$.data.password").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.passwordHash").doesNotHaveJsonPath());

        extractResponseField(response, "accessToken");
        extractResponseField(response, "refreshToken");
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldReturnValidAccessToken() throws Exception {
        User user = createUser(EMAIL, PHONE_NUMBER, PASSWORD);

        ResultActions response = loginUser(EMAIL, PASSWORD).andExpect(status().isOk());
        String accessToken = extractResponseField(response, "accessToken");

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
    }

    @Test
    void shouldPersistRefreshTokenAndFamily() throws Exception {
        User user = createUser(EMAIL, PHONE_NUMBER, PASSWORD);
        ResultActions response = loginUser(EMAIL, PASSWORD).andExpect(status().isOk());
        String rawToken = extractResponseField(response, "refreshToken");
        String expectedHash = hashToken(rawToken);

        RefreshToken token = refreshTokenRepository.findByTokenHash(expectedHash).orElseThrow();
        assertEquals(expectedHash, token.getTokenHash());
        assertNotEquals(rawToken, token.getTokenHash());
        assertTrue(token.getExpiresAt().isAfter(Instant.now()));
        assertActiveSession(user, token);
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldRejectNonExistingEmail() throws Exception {
        assertRejectedLogin(loginUser(EMAIL, PASSWORD))
                .andExpect(jsonPath("$.message").value("Email hoặc mật khẩu không chính xác."));

        assertBusinessTableCounts(0, 0, 0, 0);
    }

    @Test
    void shouldRejectIncorrectPassword() throws Exception {
        User existing = createUser(EMAIL, PHONE_NUMBER, PASSWORD);

        assertRejectedLogin(loginUser(EMAIL, "WrongPassword123!"));

        assertUnchangedUser(existing);
        assertBusinessTableCounts(1, 0, 0, 0);
    }

    @Test
    void shouldRejectLockedUser() throws Exception {
        User user = createUser(EMAIL, PHONE_NUMBER, PASSWORD);
        ReflectionTestUtils.setField(user, "status", UserStatus.LOCKED);
        userRepository.saveAndFlush(user);

        assertRejectedLogin(loginUser(EMAIL, PASSWORD));

        assertEquals(UserStatus.LOCKED, userRepository.findById(user.getId()).orElseThrow().getStatus());
        assertBusinessTableCounts(1, 0, 0, 0);
    }

    @Test
    void shouldRejectInvalidLoginEmail() throws Exception {
        loginUser("invalid-email", PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.message").value("must be a well-formed email address"));

        assertBusinessTableCounts(0, 0, 0, 0);
    }

    @Test
    void shouldRejectBlankLoginPassword() throws Exception {
        loginUser(EMAIL, "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.message").value(
                        anyOf(is("must not be blank"), is("size must be between 8 and 72"))));

        assertBusinessTableCounts(0, 0, 0, 0);
    }

    @Test
    void shouldNotCreateRefreshTokenWhenLoginFails() throws Exception {
        User user = createUser(EMAIL, PHONE_NUMBER, PASSWORD);
        ResultActions response = loginUser(EMAIL, PASSWORD).andExpect(status().isOk());
        String hash = hashToken(extractResponseField(response, "refreshToken"));
        RefreshToken original = refreshTokenRepository.findByTokenHash(hash).orElseThrow();
        assertBusinessTableCounts(1, 0, 1, 1);

        assertRejectedLogin(loginUser(EMAIL, "WrongPassword123!"));

        RefreshToken reloaded = refreshTokenRepository.findById(original.getId()).orElseThrow();
        assertEquals(hash, reloaded.getTokenHash());
        assertEquals(original.getFamilyId(), reloaded.getFamilyId());
        assertActiveSession(user, reloaded);
        assertBusinessTableCounts(1, 0, 1, 1);
    }

    @Test
    void shouldCreateIndependentFamiliesForMultipleLogins() throws Exception {
        User user = createUser(EMAIL, PHONE_NUMBER, PASSWORD);
        ResultActions firstLogin = loginUser(EMAIL, PASSWORD).andExpect(status().isOk());
        ResultActions secondLogin = loginUser(EMAIL, PASSWORD).andExpect(status().isOk());
        String firstRawToken = extractResponseField(firstLogin, "refreshToken");
        String secondRawToken = extractResponseField(secondLogin, "refreshToken");

        assertNotEquals(firstRawToken, secondRawToken);
        RefreshToken first = refreshTokenRepository.findByTokenHash(hashToken(firstRawToken)).orElseThrow();
        RefreshToken second = refreshTokenRepository.findByTokenHash(hashToken(secondRawToken)).orElseThrow();
        assertNotEquals(first.getId(), second.getId());
        assertNotEquals(first.getFamilyId(), second.getFamilyId());
        assertActiveSession(user, first);
        assertActiveSession(user, second);
        assertBusinessTableCounts(1, 0, 2, 2);
    }

    private String hashToken(String rawToken) throws NoSuchAlgorithmException {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    private String extractResponseField(ResultActions response, String fieldName) throws Exception {
        String responseBody = response.andReturn().getResponse().getContentAsString();
        String field = objectMapper.readTree(responseBody).path("data").path(fieldName).asString("");
        assertFalse(field.isBlank(), () -> "Expected a non-blank data." + fieldName);
        return field;
    }

    private ResultActions assertRejectedLogin(ResultActions response) throws Exception {
        return response.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.data.accessToken").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.refreshToken").doesNotHaveJsonPath());
    }

    private void assertActiveSession(User user, RefreshToken token) {
        assertNotNull(token.getId());
        assertEquals(user.getId(), token.getUser().getId());
        assertNull(token.getRevokedAt());
        assertNull(token.getReplacedByToken());
        assertTrue(token.isActive());

        RefreshTokenFamily family = familyRepository.findById(token.getFamilyId()).orElseThrow();
        assertNotNull(family.getId());
        assertEquals(user.getId(), family.getUser().getId());
        assertNull(family.getRevokedAt());
        assertTrue(family.isActive());
    }

    private void enableWalletInsertFailure() {
        jdbcTemplate.execute("""
                CREATE FUNCTION public.test_fail_wallet_insert()
                RETURNS TRIGGER AS $$
                BEGIN
                    IF NOT EXISTS (
                        SELECT 1
                        FROM public.users
                        WHERE id = NEW.user_id
                    ) THEN
                        RAISE EXCEPTION 'User was not inserted before wallet'
                            USING ERRCODE = 'P0001';
                    END IF;

                    RAISE EXCEPTION 'Simulated wallet insert failure'
                        USING ERRCODE = '23514';
                END;
                $$ LANGUAGE plpgsql;
                """);
        jdbcTemplate.execute("""
                CREATE TRIGGER test_wallet_insert_failure
                BEFORE INSERT ON public.wallets
                FOR EACH ROW
                EXECUTE FUNCTION public.test_fail_wallet_insert();
                """);
    }

    private void disableWalletInsertFailure() {
        jdbcTemplate.execute("DROP TRIGGER IF EXISTS test_wallet_insert_failure ON public.wallets");
        jdbcTemplate.execute("DROP FUNCTION IF EXISTS public.test_fail_wallet_insert()");
    }

    private ResultActions assertRejectedRegistration(ResultActions response) throws Exception {
        return response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    private void assertUnchangedUser(User existing) {
        User reloaded = userRepository.findById(existing.getId()).orElseThrow();
        assertEquals(existing.getEmail(), reloaded.getEmail());
        assertEquals(existing.getPhoneNumber(), reloaded.getPhoneNumber());
        assertEquals(existing.getPasswordHash(), reloaded.getPasswordHash());
        assertEquals(existing.getRole(), reloaded.getRole());
        assertEquals(existing.getStatus(), reloaded.getStatus());
    }

    private ResultActions registerUser(String email, String phoneNumber, String password) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(email, phoneNumber, password);
        return mockMvc.perform(post("/api/users/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    private ResultActions loginUser(String email, String password) throws Exception {
        LoginRequest request = new LoginRequest(email, password);
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    private User createUser(String email, String phoneNumber, String password) {
        User user = new User(email, phoneNumber);
        user.setPasswordHash(passwordEncoder.encode(password));
        return userRepository.saveAndFlush(user);
    }

    private void assertBusinessTableCounts(long users, long wallets, long tokens, long families) {
        assertEquals(users, userRepository.count(), "User count");
        assertEquals(wallets, walletRepository.count(), "Wallet count");
        assertEquals(tokens, refreshTokenRepository.count(), "Refresh token count");
        assertEquals(families, familyRepository.count(), "Refresh token family count");
    }
}
