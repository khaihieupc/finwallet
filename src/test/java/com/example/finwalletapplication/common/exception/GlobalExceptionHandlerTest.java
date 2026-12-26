package com.example.finwalletapplication.common.exception;

import com.example.finwalletapplication.common.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler =
            new GlobalExceptionHandler();
    @Test
    void handleUserNotAuthenticatedExceptionReturnsUnauthorized() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleUserNotAuthenticatedException();

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals("Bearer", response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE));
        ApiResponse<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(401, body.getStatus());
        assertEquals("Authentication required", body.getMessage());
        assertNull(body.getData());
    }
    @Test
    void handleUserLockedExceptionReturnsForbidden() {
        ResponseEntity<ApiResponse<Void>> response = handler.handleUserLockedException();

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNull(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE));
        ApiResponse<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(403, body.getStatus());
        assertEquals("User account is locked", body.getMessage());
        assertNull(body.getData());
    }

    @Test
    void handleWalletNotFoundExceptionReturnsNotFound() {
        ResponseEntity<ApiResponse<Void>> response = handler.handleWalletNotFoundException();

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNull(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE));
        ApiResponse<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(404, body.getStatus());
        assertEquals("Wallet not found", body.getMessage());
        assertNull(body.getData());
    }
}
