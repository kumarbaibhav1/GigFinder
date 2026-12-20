package com.gigfinder;

import com.gigfinder.repository.CategoryRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Starts the app with the "postgres" profile against a real PostgreSQL server: Flyway
 * must apply every migration and Hibernate must accept the resulting schema
 * (ddl-auto=validate), or the context fails to start.
 */
@SpringBootTest
@ActiveProfiles("postgres")
class PostgresSchemaTest {

    private static EmbeddedPostgres postgres;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) throws IOException {
        postgres = EmbeddedPostgres.start();
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "");
        registry.add("app.jwt.secret", () -> "test-secret-0123456789-0123456789-0123456789");
    }

    @AfterAll
    static void stop() throws IOException {
        if (postgres != null) {
            postgres.close();
        }
    }

    @Autowired
    private CategoryRepository categoryRepository;

    @Test
    void migrationsMatchTheEntitiesOnPostgres() {
        assertTrue(categoryRepository.count() >= 7, "seeded categories should be present");
    }
}
