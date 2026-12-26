package com.example.finwalletapplication.common.sercurity;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {
    private static final String TOKEN = "test-token";
    private static final UUID USER_ID = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    @Mock
    private JwtService jwtService;

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain filterChain = new MockFilterChain();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void doesNotAuthenticateWithoutAuthorizationHeader() throws ServletException, IOException {
        assertNull(runFilter());
        verifyNoInteractions(jwtService);
    }

    @ParameterizedTest
    @CsvSource({
            "CUSTOMER, ROLE_CUSTOMER",
            "ADMIN, ROLE_ADMIN"
    })
    void authenticatesValidToken(String role, String expectedAuthority) throws ServletException, IOException {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        stubValidToken(role);

        Authentication authentication = runFilter();

        assertNotNull(authentication);
        assertTrue(authentication.isAuthenticated());
        assertEquals(USER_ID, authentication.getPrincipal());
        assertInstanceOf(UUID.class, authentication.getPrincipal());
        assertEquals(List.of(expectedAuthority),
                authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
    }

    @Test
    void doesNotAuthenticateInvalidToken() throws ServletException, IOException {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        when(jwtService.extractClaims(TOKEN))
                .thenThrow(new MalformedJwtException("Invalid JWT"));

        assertNull(runFilter());
        verify(jwtService).extractClaims(TOKEN);
        verifyNoMoreInteractions(jwtService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ",
            "UNKNOWN_ROLE",
            "customer",
            "admin",
            "ROLE_ADMIN"
    })
    void doesNotAuthenticateValidTokenWithInvalidRole(String role) throws ServletException, IOException {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        stubValidToken(role);

        assertNull(runFilter());
    }
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ",
            "invalid-user-id",
            "12345",
            "1-1-1-1-1"
    })
    void doesNotAuthenticateTokenWithInvalidSubject(String subject) throws ServletException, IOException {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        stubTokenClaims(subject, "CUSTOMER");

        assertNull(runFilter());
        verify(jwtService).extractClaims(TOKEN);
    }

    @Test
    void doesNotOverrideExistingAuthentication() throws ServletException, IOException {
        Authentication existingAuthentication =
                UsernamePasswordAuthenticationToken.authenticated(USER_ID, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(existingAuthentication);
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);

        assertSame(existingAuthentication, runFilter());
        verifyNoInteractions(jwtService);
    }

    @Test
    void authenticatesTokenWithUppercaseSubject() throws ServletException, IOException {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        stubTokenClaims(USER_ID.toString().toUpperCase(Locale.ROOT), "CUSTOMER");

        Authentication authentication = runFilter();

        assertNotNull(authentication);
        assertTrue(authentication.isAuthenticated());
        assertEquals(USER_ID, authentication.getPrincipal());
        assertEquals(List.of("ROLE_CUSTOMER"),
                authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
    }

    private void stubValidToken(String role) {
        stubTokenClaims(USER_ID.toString(), role);
    }

    private void stubTokenClaims(String subject, String role) {
        Claims claims = Jwts.claims()
                .subject(subject)
                .add("role", role)
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .build();
        when(jwtService.extractClaims(TOKEN)).thenReturn(claims);
    }

    private Authentication runFilter() throws ServletException, IOException {
        new JwtAuthenticationFilter(jwtService).doFilter(request, response, filterChain);
        assertSame(request, filterChain.getRequest());
        assertSame(response, filterChain.getResponse());
        return SecurityContextHolder.getContext().getAuthentication();
    }
}
