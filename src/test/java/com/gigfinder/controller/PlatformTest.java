package com.gigfinder.controller;

import com.gigfinder.model.Category;
import com.gigfinder.repository.CategoryRepository;
import com.gigfinder.service.CategoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Health checks and metrics, security headers, and the category cache. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PlatformTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private CacheManager cacheManager;
    @Autowired private CategoryRepository categoryRepository;

    // The test transaction is rolled back, but a cache isn't: start and end each test empty.
    @BeforeEach
    @AfterEach
    void clearCaches() {
        cacheManager.getCache(CategoryService.CATEGORIES).clear();
        cacheManager.getCache(CategoryService.SUBCATEGORIES).clear();
    }

    @Test
    void healthIsPublicButDetailsAndMetricsAreForAdmins() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
        mockMvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());

        mockMvc.perform(get("/actuator/health").with(user("admin@test.com").roles("ADMIN")))
                .andExpect(jsonPath("$.components.db.status").value("UP"));

        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isForbidden());
        mockMvc.perform(get("/actuator/metrics").with(user("user@test.com").roles("CLIENT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/actuator/metrics").with(user("admin@test.com").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.names", hasItem("jvm.memory.used")));
        mockMvc.perform(get("/actuator/info").with(user("admin@test.com").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void apiResponsesCarryAStrictContentSecurityPolicy() throws Exception {
        mockMvc.perform(get("/api/categories"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"));
        // The dev-only H2 console is an HTML app with inline scripts: not covered.
        mockMvc.perform(get("/h2-console/"))
                .andExpect(header().doesNotExist("Content-Security-Policy"));
    }

    @Test
    void categoriesAreCachedUntilAnAdminChangesThem() throws Exception {
        mockMvc.perform(get("/api/categories")).andExpect(status().isOk());

        // Written behind the service's back: the cached list doesn't know about it yet.
        categoryRepository.save(Category.builder().name("Direct insert").build());
        mockMvc.perform(get("/api/categories"))
                .andExpect(jsonPath("$[*].name", not(hasItem("Direct insert"))));

        // An admin change clears the cache, so both show up.
        mockMvc.perform(post("/api/admin/categories").with(user("admin@test.com").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  Gardening  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Gardening"));
        mockMvc.perform(get("/api/categories"))
                .andExpect(jsonPath("$[*].name", hasItem("Direct insert")))
                .andExpect(jsonPath("$[*].name", hasItem("Gardening")));

        mockMvc.perform(post("/api/admin/categories").with(user("admin@test.com").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest());
    }
}
