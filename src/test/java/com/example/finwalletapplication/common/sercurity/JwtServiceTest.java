package com.example.finwalletapplication.common.sercurity;

import com.example.finwalletapplication.common.config.JwtProperties;
import com.example.finwalletapplication.user.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private JwtProperties jwtProperties;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtProperties = new JwtProperties();

        jwtProperties.setSecret(
                Base64.getEncoder().encodeToString(
                        new byte[32]
                )
        );

        jwtProperties.setAccessTokenExpiration(900_000L);
        jwtProperties.setRefreshTokenExpiration(604_800_000L);

        jwtService = new JwtService(jwtProperties);
    }


    @Test
    void generatesAccessTokenWithExpectedClaims() {
        User user = createUser();
        user.setPasswordHash("test-password-hash");

        String token = assertDoesNotThrow(() -> jwtService.generateAccessToken(user));
        assertNotNull(token);
        assertEquals(3, token.split("\\.", -1).length);

        Claims payload = Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtProperties.getSecret())))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        assertEquals(user.getId().toString(), payload.getSubject());
        assertEquals(user.getEmail(), payload.get("email", String.class));
        assertEquals(user.getRole().name(), payload.get("role", String.class));
        assertFalse(payload.containsKey("password"));
        assertFalse(payload.containsKey("passwordHash"));
        assertNotNull(payload.getIssuedAt());
        assertNotNull(payload.getExpiration());

        assertEquals(
                900_000L,
                payload.getExpiration().getTime() - payload.getIssuedAt().getTime()
        );
    }

    @Test
    void acceptsValidToken() {
        String token = jwtService.generateAccessToken(createUser());

        assertTrue(jwtService.validateToken(token));
    }

    @Test
    void rejectsExpiredToken() {
        Instant expiration = Instant.now().minusSeconds(60);
        String token = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .issuedAt(Date.from(expiration.minusSeconds(900)))
                .expiration(Date.from(expiration))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtProperties.getSecret())), Jwts.SIG.HS256)
                .compact();

        assertFalse(jwtService.validateToken(token));
    }

    @Test
    void rejectsTokenWithModifiedPayload() {
        User user = createUser();
        String[] original = jwtService.generateAccessToken(user).split("\\.");
        user.setEmail("changed@example.com");
        String[] modified = jwtService.generateAccessToken(user).split("\\.");
        String tamperedToken = String.join(".", original[0], modified[1], original[2]);

        assertFalse(jwtService.validateToken(tamperedToken));
    }

    @Test
    void rejectsMalformedToken() {
        assertFalse(jwtService.validateToken("not-a-jwt"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void rejectsNullOrEmptyToken(String token) {
        assertFalse(jwtService.validateToken(token));
    }

    private User createUser() {
        User user = new User("user@example.com", "0343385034");
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }
}
