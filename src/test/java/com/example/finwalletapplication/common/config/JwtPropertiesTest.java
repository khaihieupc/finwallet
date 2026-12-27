package com.example.finwalletapplication.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.junit.jupiter.api.Assertions.*;

class JwtPropertiesTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withUserConfiguration(TestConfig.class)
                    .withPropertyValues(
                            "jwt.secret=test-secret",
                            "jwt.access-token-expiration=900000",
                            "jwt.refresh-token-expiration=604800000"
                    );

    @Test
    void bindsJwtProperties() {
        contextRunner.run(context -> {
            assertNull(context.getStartupFailure());

            JwtProperties jwtProperties =
                    context.getBean(JwtProperties.class);

            assertNotNull(jwtProperties);
            assertEquals("test-secret", jwtProperties.getSecret());

            assertEquals(
                    900_000L,
                    jwtProperties.getAccessTokenExpiration()
            );

            assertEquals(
                    604_800_000L,
                    jwtProperties.getRefreshTokenExpiration()
            );
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(JwtProperties.class)
    static class TestConfig {
    }
}