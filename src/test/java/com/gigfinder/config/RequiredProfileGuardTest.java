package com.gigfinder.config;

import com.gigfinder.GigFinderApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequiredProfileGuardTest {

    @Test
    void refusesToStartWithoutAProfile() {
        // Overrides the dev default that src/test/resources/config/application.properties sets.
        assertThatThrownBy(() -> new SpringApplicationBuilder(GigFinderApplication.class)
                .run("--spring.profiles.default=default", "--server.port=0"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("--spring.profiles.active=postgres");
    }

    @Test
    void acceptsDevPostgresAndRejectsOthers() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("postgres");
        assertThatCode(() -> RequiredProfileGuard.check(env)).doesNotThrowAnyException();

        env.setActiveProfiles("dev");
        assertThatCode(() -> RequiredProfileGuard.check(env)).doesNotThrowAnyException();

        env.setActiveProfiles("prod");
        assertThatThrownBy(() -> RequiredProfileGuard.check(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[prod]");
    }
}
