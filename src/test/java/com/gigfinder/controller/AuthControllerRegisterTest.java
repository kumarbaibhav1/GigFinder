package com.gigfinder.controller;

import com.gigfinder.repository.UserRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthControllerRegisterTest {

    private static final String EMAIL = "new.user@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @ParameterizedTest
    @ValueSource(strings = {"CLIENT", "WORKER"})
    void allowsPublicRoles(String role) throws Exception {
        register(role)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value(role));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "USER"})
    void rejectsOtherRolesWithoutCreatingAUser(String role) throws Exception {
        register(role).andExpect(status().isBadRequest());

        assertTrue(userRepository.findByEmail(EMAIL).isEmpty());
    }

    @org.junit.jupiter.api.Test
    void duplicatePhoneIsAClearConflict() throws Exception {
        register("CLIENT").andExpect(status().isCreated());
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Other","email":"other@example.com","phone":"9000000001","password":"secret12","role":"CLIENT"}
                        """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Phone number already registered"));
    }

    @org.junit.jupiter.api.Test
    void validationErrorsExplainTheProblem() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Short","email":"short@example.com","phone":"9000000009","password":"123","role":"CLIENT"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Password must be at least 6 characters long"));
    }

    private ResultActions register(String role) throws Exception {
        String body = """
                {"name":"New User","email":"%s","phone":"9000000001","password":"secret12","role":"%s"}
                """.formatted(EMAIL, role);
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
