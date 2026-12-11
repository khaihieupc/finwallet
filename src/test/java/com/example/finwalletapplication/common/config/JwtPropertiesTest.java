package com.example.finwalletapplication.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(properties = {
        "jwt.access-token-expiration=900000",
})
class JwtPropertiesTest {

    @Autowired
    private JwtProperties jwtProperties;

    @Test
    void bindsJwtProperties() {
        assertNotNull(jwtProperties);

        String secret = jwtProperties.getSecret();
        assertNotNull(secret, "jwt.secret must be configured");
        assertFalse(secret.isBlank(), "jwt.secret must not be blank");
        assertEquals(900_000L, jwtProperties.getAccessTokenExpiration());
    }
}
