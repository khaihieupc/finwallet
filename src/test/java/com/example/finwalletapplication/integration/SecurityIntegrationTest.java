package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.auth.dto.LoginRequest;
import com.example.finwalletapplication.common.config.JwtProperties;
import com.example.finwalletapplication.common.sercurity.JwtService;
import com.example.finwalletapplication.user.entity.User;
import com.example.finwalletapplication.user.enums.UserRole;
import com.example.finwalletapplication.user.enums.UserStatus;
import com.example.finwalletapplication.user.repository.UserRepository;
import com.example.finwalletapplication.wallet.entity.Wallet;
import com.example.finwalletapplication.wallet.enums.WalletStatus;
import com.example.finwalletapplication.wallet.repository.WalletRepository;
import com.example.finwalletapplication.wallet.service.WalletService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityIntegrationTest extends AbstractIntegrationTest {
    private static final String PASSWORD = "Password123!";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JwtProperties jwtProperties;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WalletService walletService;

    @Test
    void shouldAuthenticateValidAccessToken() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        String token = generateAccessToken(user);
        assertTrue(jwtService.validateToken(token));
        getCurrentUser(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(user.getId().toString()));
    }

    @Test
    void shouldRejectMissingAuthorizationHeader() throws Exception {
        assertUnauthorized(getCurrentUser(null));
    }

    @Test
    void shouldRejectInvalidAuthorizationScheme() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        assertUnauthorized(mockMvc.perform(get("/api/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Basic " + generateAccessToken(user))));
    }

    @Test
    void shouldRejectBlankBearerToken() throws Exception {
        assertUnauthorized(getCurrentUser(""));
    }

    @Test
    void shouldRejectMalformedJwt() throws Exception {
        assertUnauthorized(getCurrentUser("malformed.jwt"));
    }

    @Test
    void shouldRejectExpiredJwt() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        Instant now = Instant.now();
        String token = Jwts.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now.minusSeconds(120)))
                .expiration(Date.from(now.minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtProperties.getSecret())), Jwts.SIG.HS256)
                .compact();

        assertUnauthorized(getCurrentUser(token));
    }

    @Test
    void shouldRejectJwtSignedWithDifferentSecret() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        Instant now = Instant.now();
        String token = Jwts.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(60)))
                .signWith(Jwts.SIG.HS256.key().build(), Jwts.SIG.HS256)
                .compact();

        assertUnauthorized(getCurrentUser(token));
    }

    @Test
    void shouldRejectRefreshTokenAsAccessToken() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(user.getEmail(), PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String refreshToken = objectMapper.readTree(body).path("data").path("refreshToken").asString();

        assertUnauthorized(getCurrentUser(refreshToken));
    }

    @Test
    void shouldAllowCustomerToReadOwnProfile() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        getCurrentUser(generateAccessToken(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(user.getId().toString()))
                .andExpect(jsonPath("$.data.email").value(user.getEmail()))
                .andExpect(jsonPath("$.data.role").value("CUSTOMER"));
    }

    @Test
    void shouldAllowAdminToReadOwnProfile() throws Exception {
        User user = createUser("admin@example.com", "0912345678", UserRole.ADMIN);
        getCurrentUser(generateAccessToken(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(user.getId().toString()))
                .andExpect(jsonPath("$.data.email").value(user.getEmail()))
                .andExpect(jsonPath("$.data.role").value("ADMIN"));
    }

    @Test
    void shouldForbidCustomerToLockWallet() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        User walletOwner = createUser("owner@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(walletOwner);

        assertForbidden(lockWallet(wallet.getId(), generateAccessToken(user)));

        assertEquals(WalletStatus.ACTIVE, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldForbidCustomerToUnlockWallet() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        User walletOwner = createUser("owner@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(walletOwner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);

        assertForbidden(unlockWallet(wallet.getId(), generateAccessToken(user)));

        assertEquals(WalletStatus.LOCKED, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldAllowAdminToLockWallet() throws Exception {
        User user = createUser("admin@example.com", "0912345678", UserRole.ADMIN);
        User walletOwner = createUser("owner@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(walletOwner);

        lockWallet(wallet.getId(), generateAccessToken(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.status").value("LOCKED"));

        assertEquals(WalletStatus.LOCKED, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldAllowAdminToUnlockWallet() throws Exception {
        User user = createUser("admin@example.com", "0912345678", UserRole.ADMIN);
        User walletOwner = createUser("owner@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(walletOwner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);

        unlockWallet(wallet.getId(), generateAccessToken(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.id").value(wallet.getId().toString()))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        assertEquals(WalletStatus.ACTIVE, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldDenyLockWalletWithoutAdminAuthority() throws Exception {
        User user = createUser("admin@example.com", "0912345678", UserRole.ADMIN);
        User walletOwner = createUser("owner@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(walletOwner);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        SecurityContextHolder.setContext(context);
        try {
            assertThrows(AccessDeniedException.class,
                    () -> walletService.lockWallet(user.getId(), wallet.getId()));
        } finally {
            SecurityContextHolder.clearContext();
        }

        assertEquals(WalletStatus.ACTIVE, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldDenyUnlockWalletWithoutAdminAuthority() throws Exception {
        User user = createUser("admin@example.com", "0912345678", UserRole.ADMIN);
        User walletOwner = createUser("owner@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(walletOwner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        SecurityContextHolder.setContext(context);
        try {
            assertThrows(AccessDeniedException.class,
                    () -> walletService.unlockWallet(user.getId(), wallet.getId()));
        } finally {
            SecurityContextHolder.clearContext();
        }

        assertEquals(WalletStatus.LOCKED, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldAllowAdminToLockWalletThroughService() throws Exception {
        User user = createUser("admin@example.com", "0912345678", UserRole.ADMIN);
        User walletOwner = createUser("owner@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(walletOwner);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        SecurityContextHolder.setContext(context);
        try {
            Wallet result = walletService.lockWallet(user.getId(), wallet.getId());
            assertEquals(wallet.getId(), result.getId());
            assertEquals(WalletStatus.LOCKED, result.getStatus());
        } finally {
            SecurityContextHolder.clearContext();
        }

        assertEquals(WalletStatus.LOCKED, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldAllowAdminToUnlockWalletThroughService() throws Exception {
        User user = createUser("admin@example.com", "0912345678", UserRole.ADMIN);
        User walletOwner = createUser("owner@example.com", "0987654321", UserRole.CUSTOMER);
        Wallet wallet = createWallet(walletOwner);
        wallet.lock();
        walletRepository.saveAndFlush(wallet);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        SecurityContextHolder.setContext(context);
        try {
            Wallet result = walletService.unlockWallet(user.getId(), wallet.getId());
            assertEquals(wallet.getId(), result.getId());
            assertEquals(WalletStatus.ACTIVE, result.getStatus());
        } finally {
            SecurityContextHolder.clearContext();
        }

        assertEquals(WalletStatus.ACTIVE, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldReturnUnauthorizedResponseContract() throws Exception {
        assertUnauthorized(mockMvc.perform(
                patch("/api/admin/wallets/{walletId}/lock", UUID.randomUUID())));
    }

    @Test
    void shouldReturnForbiddenResponseContract() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        assertForbidden(lockWallet(UUID.randomUUID(), generateAccessToken(user)));
    }

    @Test
    void shouldRejectJwtForMissingUser() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        String accessToken = generateAccessToken(user);
        userRepository.deleteById(user.getId());

        assertUnauthorized(getCurrentUser(accessToken));
    }

    @Test
    void shouldRejectJwtForLockedUser() throws Exception {
        User user = createUser("customer@example.com", "0912345678", UserRole.CUSTOMER);
        String accessToken = generateAccessToken(user);
        ReflectionTestUtils.setField(user, "status", UserStatus.LOCKED);
        userRepository.saveAndFlush(user);

        getCurrentUser(accessToken)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("User account is locked"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void shouldDenyAdminAccessAfterRoleChangesToCustomer() throws Exception {
        User user = createUser("admin@example.com", "0912345678", UserRole.ADMIN);
        String accessToken = generateAccessToken(user);
        ReflectionTestUtils.setField(user, "role", UserRole.CUSTOMER);
        userRepository.saveAndFlush(user);
        Wallet wallet = createWallet(user);

        assertForbidden(lockWallet(wallet.getId(), accessToken));

        assertEquals(WalletStatus.ACTIVE, walletRepository.findById(wallet.getId()).orElseThrow().getStatus());
    }

    @Test
    void shouldAllowPublicHealthRequestWithoutJwt() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data").value("UP"));
    }

    private User createUser(String email, String phoneNumber, UserRole role) {
        User user = new User(email, phoneNumber);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        ReflectionTestUtils.setField(user, "role", role);
        return userRepository.saveAndFlush(user);
    }

    private Wallet createWallet(User user) {
        return walletRepository.saveAndFlush(new Wallet(user));
    }

    private String generateAccessToken(User user) {
        return jwtService.generateAccessToken(user);
    }

    private ResultActions getCurrentUser(String accessToken) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/users/me");
        if (accessToken != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        }
        return mockMvc.perform(request);
    }

    private ResultActions lockWallet(UUID walletId, String accessToken) throws Exception {
        return mockMvc.perform(patch("/api/admin/wallets/{walletId}/lock", walletId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private ResultActions unlockWallet(UUID walletId, String accessToken) throws Exception {
        return mockMvc.perform(patch("/api/admin/wallets/{walletId}/unlock", walletId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private void assertUnauthorized(ResultActions response) throws Exception {
        response.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication required"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    private void assertForbidden(ResultActions response) throws Exception {
        response.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
    }
}
