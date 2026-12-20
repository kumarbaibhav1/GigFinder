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

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void migrationsMatchTheEntitiesOnPostgres() {
        assertTrue(categoryRepository.count() >= 7, "seeded categories should be present");
    }

    /** V5 (a Java migration) must have swapped PostgreSQL's auto-named check for the new one. */
    @Test
    void documentTypesAllowAddressProof() {
        java.util.List<String> checks = jdbc.queryForList(
                "SELECT cc.check_clause FROM information_schema.table_constraints tc "
                        + "JOIN information_schema.check_constraints cc ON cc.constraint_name = tc.constraint_name "
                        + "WHERE tc.table_name = 'documents' AND cc.check_clause LIKE '%AADHAAR_CARD%'",
                String.class);
        org.junit.jupiter.api.Assertions.assertEquals(1, checks.size(), "exactly one type check: " + checks);
        assertTrue(checks.get(0).contains("ADDRESS_PROOF"), checks.get(0));
    }
}
