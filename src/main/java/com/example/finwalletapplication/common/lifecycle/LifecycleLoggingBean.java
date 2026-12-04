package com.example.finwalletapplication.common.lifecycle;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LifecycleLoggingBean {

    private static final Logger LOGGER = LoggerFactory.getLogger(LifecycleLoggingBean.class);

    @PostConstruct
    void logInitialization() {
        LOGGER.info("@PostConstruct: LifecycleLoggingBean initialized");
    }

    @PreDestroy
    void logDestruction() {
        LOGGER.info("@PreDestroy: LifecycleLoggingBean destroyed");
    }
}
