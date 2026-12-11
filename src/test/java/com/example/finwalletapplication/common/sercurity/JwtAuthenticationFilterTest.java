package com.example.finwalletapplication.common.sercurity;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {
    private static final String TOKEN = "test-token";
    private static final String USER_ID = "user-123";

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

    @Test
    void authenticatesValidToken() throws ServletException, IOException {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        stubValidToken("CUSTOMER");

        Authentication authentication = runFilter();

        assertNotNull(authentication);
        assertTrue(authentication.isAuthenticated());
        assertEquals(USER_ID, authentication.getPrincipal());
        assertEquals(List.of("ROLE_CUSTOMER"),
                authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
    }

    @Test
    void doesNotAuthenticateInvalidToken() throws ServletException, IOException {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        when(jwtService.validateToken(TOKEN)).thenReturn(false);

        assertNull(runFilter());
        verify(jwtService, never()).extractClaims(TOKEN);
    }

    @Test
    void doesNotAuthenticateValidTokenWithInvalidRole() throws ServletException, IOException {
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
        stubValidToken("UNKNOWN_ROLE");

        assertNull(runFilter());
    }

    private void stubValidToken(String role) {
        Claims claims = Jwts.claims()
                .subject(USER_ID)
                .add("role", role)
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .build();
        when(jwtService.validateToken(TOKEN)).thenReturn(true);
        when(jwtService.extractClaims(TOKEN)).thenReturn(claims);
    }

    private Authentication runFilter() throws ServletException, IOException {
        new JwtAuthenticationFilter(jwtService).doFilter(request, response, filterChain);
        assertSame(request, filterChain.getRequest());
        assertSame(response, filterChain.getResponse());
        return SecurityContextHolder.getContext().getAuthentication();
    }
}
