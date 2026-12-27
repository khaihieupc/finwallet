package com.example.finwalletapplication.common.exception;

import com.example.finwalletapplication.common.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

    @Test
    void handleInvalidWalletIdReturnsBadRequest() {
        MethodArgumentTypeMismatchException exception = typeMismatch("walletId", UUID.class);

        assertErrorResponse(handler.handleMethodArgumentTypeMismatchException(exception),
                HttpStatus.BAD_REQUEST, "Invalid wallet ID");
    }

    @ParameterizedTest
    @MethodSource("invalidRequestParameters")
    void handleInvalidRequestParameterReturnsBadRequest(String name, Class<?> requiredType) {
        MethodArgumentTypeMismatchException exception = typeMismatch(name, requiredType);

        assertErrorResponse(handler.handleMethodArgumentTypeMismatchException(exception),
                HttpStatus.BAD_REQUEST, "Invalid request parameter");
    }

    static Stream<Arguments> invalidRequestParameters() {
        return Stream.of(
                Arguments.of("userId", UUID.class),
                Arguments.of("walletId", Long.class),
                Arguments.of("walletId", null)
        );
    }

    @Test
    void handleAccessDeniedExceptionReturnsForbidden() {
        assertErrorResponse(handler.handleAccessDeniedException(), HttpStatus.FORBIDDEN, "Access denied");
    }

    @Test
    void handleOptimisticLockingFailureExceptionReturnsConflict() {
        assertErrorResponse(handler.handleOptimisticLockingFailureException(),
                HttpStatus.CONFLICT, "Wallet was modified concurrently");
    }

    private MethodArgumentTypeMismatchException typeMismatch(
            String name, Class<?> requiredType) {

        MethodArgumentTypeMismatchException exception =
                mock(MethodArgumentTypeMismatchException.class);

        when(exception.getName()).thenReturn(name);

        if ("walletId".equals(name)) {
            doReturn(requiredType).when(exception).getRequiredType();
        }

        return exception;
    }

    private void assertErrorResponse(ResponseEntity<ApiResponse<Void>> response,
                                     HttpStatus expectedStatus, String expectedMessage) {
        assertEquals(expectedStatus, response.getStatusCode());
        assertNull(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE));
        ApiResponse<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(expectedStatus.value(), body.getStatus());
        assertEquals(expectedMessage, body.getMessage());
        assertNull(body.getData());
    }
}
