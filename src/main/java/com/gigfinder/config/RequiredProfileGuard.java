package com.gigfinder.config;

import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Profiles;

import java.util.Arrays;

/**
 * Stops the application before anything starts when neither the {@code dev} nor the
 * {@code postgres} profile is active. Without this, a deployment that forgot to pick a
 * profile would come up on a throwaway in-memory database (or fail later with a
 * confusing datasource error). Registered in META-INF/spring.factories so it runs
 * however the app is launched.
 */
public class RequiredProfileGuard implements ApplicationListener<ApplicationEnvironmentPreparedEvent>, Ordered {

    static final Profiles SUPPORTED = Profiles.of("dev | postgres");

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        check(event.getEnvironment());
    }

    static void check(ConfigurableEnvironment environment) {
        if (!environment.acceptsProfiles(SUPPORTED)) {
            String[] active = environment.getActiveProfiles();
            throw new IllegalStateException(
                    "No GigFinder profile selected (active profiles: "
                    + (active.length == 0 ? "none" : Arrays.toString(active)) + "). "
                    + "Run with --spring.profiles.active=postgres (or SPRING_PROFILES_ACTIVE=postgres, "
                    + "\"cloud\" also works) for a real database, or 'dev' for local development "
                    + "with in-memory H2 and demo accounts.");
        }
    }

    /** After Spring Boot has read the config files and expanded profile groups. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
