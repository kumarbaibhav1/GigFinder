package com.gigfinder.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gigfinder.model.ClientProfile;
import com.gigfinder.model.Job;
import com.gigfinder.model.User;
import com.gigfinder.model.WorkerProfile;
import com.gigfinder.model.enums.JobStatus;
import com.gigfinder.model.enums.Role;
import com.gigfinder.model.enums.VerificationStatus;
import com.gigfinder.repository.ClientProfileRepository;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.repository.WorkerProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The seeded client (user@test.com) posts a job; a verified worker does it. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class JobCompletionTest {

    private static final RequestPostProcessor CLIENT = user("user@test.com").roles("CLIENT");
    private static final RequestPostProcessor WORKER = user("done.worker@example.com").roles("WORKER");
    private static final RequestPostProcessor OUTSIDER = user("nosy.client@example.com").roles("CLIENT");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private WorkerProfileRepository workerProfileRepository;
    @Autowired private JobRepository jobRepository;

    private Long jobId;

    @BeforeEach
    void createAcceptedAndStartedJob() throws Exception {
        User workerUser = userRepository.save(User.builder()
                .name("Done Worker").email("done.worker@example.com").phone("9000000444")
                .passwordHash("x").role(Role.WORKER).build());
        workerProfileRepository.save(WorkerProfile.builder()
                .user(workerUser).verificationStatus(VerificationStatus.VERIFIED).build());

        userRepository.save(User.builder()
                .name("Nosy Client").email("nosy.client@example.com").phone("9000000777")
                .passwordHash("x").role(Role.CLIENT).build());

        User client = userRepository.findByEmail("user@test.com").orElseThrow();
        ClientProfile clientProfile = clientProfileRepository.findByUser(client).orElseThrow();
        jobId = jobRepository.save(Job.builder()
                .title("Paint wall").client(clientProfile).status(JobStatus.OPEN).build()).getId();

        mockMvc.perform(put("/api/jobs/{id}/accept", jobId).with(WORKER)).andExpect(status().isOk());
        mockMvc.perform(put("/api/jobs/{id}/start", jobId).with(WORKER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void startedJobCompletesWithTheClientsCode() throws Exception {
        complete("{\"otp\":\"%s\"}".formatted(clientCode()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void completionNeedsACode() throws Exception {
        complete("{}").andExpect(status().isBadRequest());
        String code = clientCode();
        String wrong = code.equals("000000") ? "111111" : "000000";
        complete("{\"otp\":\"%s\"}".formatted(wrong)).andExpect(status().isBadRequest());
    }

    @Test
    void onlyTheClientCanReadTheCode() throws Exception {
        mockMvc.perform(get("/api/jobs/{id}/completion-code", jobId).with(WORKER))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/jobs/{id}/completion-code", jobId))
                .andExpect(status().isForbidden());
    }

    @Test
    void workerSeesAcceptedJobUnderMyJobs() throws Exception {
        mockMvc.perform(get("/api/jobs/me").with(WORKER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(jobId))
                .andExpect(jsonPath("$[0].status").value("IN_PROGRESS"));
    }

    @Test
    void takenJobIsVisibleOnlyToItsParticipants() throws Exception {
        mockMvc.perform(get("/api/jobs/{id}", jobId)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/jobs/{id}", jobId).with(OUTSIDER)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/jobs/{id}", jobId).with(CLIENT)).andExpect(status().isOk());
        mockMvc.perform(get("/api/jobs/{id}", jobId).with(WORKER)).andExpect(status().isOk());
    }

    @Test
    void openJobIsPublic() throws Exception {
        User client = userRepository.findByEmail("user@test.com").orElseThrow();
        Long openId = jobRepository.save(Job.builder().title("Open job")
                .client(clientProfileRepository.findByUser(client).orElseThrow())
                .status(JobStatus.OPEN).build()).getId();
        mockMvc.perform(get("/api/jobs/{id}", openId)).andExpect(status().isOk());
    }

    private String clientCode() throws Exception {
        String body = mockMvc.perform(get("/api/jobs/{id}/completion-code", jobId).with(CLIENT))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("code").asText();
    }

    private org.springframework.test.web.servlet.ResultActions complete(String body) throws Exception {
        return mockMvc.perform(put("/api/jobs/{id}/complete", jobId).with(WORKER)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void badSearchInputIsRejectedWithAReasonNotAServerError() throws Exception {
        mockMvc.perform(get("/api/jobs/search").param("status", "bogus").with(CLIENT))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Unknown job status: bogus"));
        mockMvc.perform(get("/api/jobs/search").param("page", "-1").with(CLIENT))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/jobs/search").param("status", "open").with(CLIENT))
                .andExpect(status().isOk());
    }
}
