package com.gigfinder.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gigfinder.model.ClientProfile;
import com.gigfinder.model.Job;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.JobStatus;
import com.gigfinder.repository.ClientProfileRepository;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin actions end to end: approving new workers, bans, and the package catalogue. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminFlowTest {

    private static final RequestPostProcessor ADMIN = user("admin@test.com").roles("ADMIN");
    private static final RequestPostProcessor CLIENT = user("user@test.com").roles("CLIENT");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private JobRepository jobRepository;

    @Test
    void workerWhoSignsUpInTheAppCanBeApprovedAndThenAcceptJobs() throws Exception {
        // Registered exactly as the register page does it: no verificationType.
        String body = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New Worker","email":"new.worker@example.com","phone":"9000000888",
                                 "password":"secret12","role":"WORKER"}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        RequestPostProcessor worker = user("new.worker@example.com").roles("WORKER");

        String pending = mockMvc.perform(get("/api/admin/workers/pending").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].email", hasItem("new.worker@example.com")))
                .andReturn().getResponse().getContentAsString();
        long workerProfileId = 0;
        for (var node : objectMapper.readTree(pending)) {
            if ("new.worker@example.com".equals(node.get("email").asText())) {
                workerProfileId = node.get("id").asLong();
            }
        }

        mockMvc.perform(post("/api/admin/workers/{id}/approve", workerProfileId).with(ADMIN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/dashboard").with(ADMIN))
                .andExpect(jsonPath("$.verifiedWorkers", greaterThanOrEqualTo(1)));

        User client = userRepository.findByEmail("user@test.com").orElseThrow();
        ClientProfile profile = clientProfileRepository.findByUser(client).orElseThrow();
        Long jobId = jobRepository.save(Job.builder().title("Fix door").client(profile)
                .status(JobStatus.OPEN).build()).getId();
        mockMvc.perform(put("/api/jobs/{id}/accept", jobId).with(worker))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
    }

    @Test
    void bannedUserCannotLogInAndExistingTokenStopsWorking() throws Exception {
        String token = loginToken("user@test.com", "secret12");
        withToken(get("/api/wallet/balance"), token).andExpect(status().isOk());

        Long clientId = userRepository.findByEmail("user@test.com").orElseThrow().getId();
        mockMvc.perform(post("/api/admin/users/{id}/ban", clientId).with(ADMIN)).andExpect(status().isOk());

        withToken(get("/api/wallet/balance"), token).andExpect(status().isForbidden());
        login("user@test.com", "secret12")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("This account has been suspended"));

        mockMvc.perform(post("/api/admin/users/{id}/unban", clientId).with(ADMIN)).andExpect(status().isOk());
        withToken(get("/api/wallet/balance"), token).andExpect(status().isOk());
    }

    @Test
    void adminsCannotBeBanned() throws Exception {
        Long adminId = userRepository.findByEmail("admin@test.com").orElseThrow().getId();
        mockMvc.perform(post("/api/admin/users/{id}/ban", adminId).with(ADMIN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyAdminsManageServicePackages() throws Exception {
        String pkg = "{\"name\":\"Deep clean\",\"basePrice\":999}";
        mockMvc.perform(post("/api/service-packages").with(CLIENT)
                        .contentType(MediaType.APPLICATION_JSON).content(pkg))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/service-packages").with(ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content(pkg))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/service-packages").with(CLIENT))
                .andExpect(status().isOk());
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    private String loginToken(String email, String password) throws Exception {
        String body = login(email, password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private ResultActions withToken(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                                    String token) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }
}
