package com.example.finwalletapplication.common.sercurity;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class JwtAuthenticationEntryPointTest {
    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final JwtAuthenticationEntryPoint entryPoint = new JwtAuthenticationEntryPoint(objectMapper);

    @Test
    void commenceReturnsUnauthorizedResponse() throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        entryPoint.commence(new MockHttpServletRequest(), response, new BadCredentialsException("Invalid credentials"));

        assertEquals(401, response.getStatus());
        assertTrue(MediaType.APPLICATION_JSON.isCompatibleWith(MediaType.parseMediaType(response.getContentType())));
        assertEquals(StandardCharsets.UTF_8.name(), response.getCharacterEncoding());

        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertEquals(401, body.get("status").intValue());
        assertEquals("Authentication required", body.get("message").asString());
        assertTrue(body.get("data").isNull());
    }

    @Test
    void commenceDoesNotExposeExceptionDetails() throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        BadCredentialsException exception = new BadCredentialsException("Internal JWT validation detail");

        entryPoint.commence(new MockHttpServletRequest(), response, exception);

        String json = response.getContentAsString();
        assertFalse(json.contains(exception.getMessage()));
        assertFalse(json.contains(exception.getClass().getSimpleName()));
        assertEquals("Authentication required", objectMapper.readTree(json).get("message").asString());
    }
}
