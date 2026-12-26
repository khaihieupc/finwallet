package com.example.finwalletapplication.common.sercurity;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtAccessDeniedHandlerTest {
    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final JwtAccessDeniedHandler jwtAccessDeniedHandler = new JwtAccessDeniedHandler(objectMapper);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void handleReturnsForbiddenResponse() throws IOException {
        jwtAccessDeniedHandler.handle(new MockHttpServletRequest(), response, new AccessDeniedException("Access denied"));

        assertEquals(403, response.getStatus());
        assertTrue(MediaType.APPLICATION_JSON.isCompatibleWith(MediaType.parseMediaType(response.getContentType())));
        assertEquals(StandardCharsets.UTF_8.name(), response.getCharacterEncoding());

        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertEquals(403, body.get("status").intValue());
        assertEquals("Access denied", body.get("message").asString());
        assertTrue(body.get("data").isNull());
    }

    @Test
    void handleDoesNotExposeExceptionDetails() throws IOException {
        AccessDeniedException exception = new AccessDeniedException("Internal authorization detail");

        jwtAccessDeniedHandler.handle(new MockHttpServletRequest(), response, exception);

        String json = response.getContentAsString();
        assertFalse(json.contains(exception.getMessage()));
        assertFalse(json.contains(exception.getClass().getSimpleName()));
        assertEquals("Access denied", objectMapper.readTree(json).get("message").asString());
    }
}
