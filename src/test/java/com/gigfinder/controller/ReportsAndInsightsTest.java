package com.gigfinder.controller;

import com.fasterxml.jackson.databind.JsonNode;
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

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** User reports reaching the admins, and the admin insights built from real data. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReportsAndInsightsTest {

    private static final RequestPostProcessor ADMIN = user("admin@test.com").roles("ADMIN");
    private static final RequestPostProcessor CLIENT = user("user@test.com").roles("CLIENT");
    private static final RequestPostProcessor WORKER = user("rep.worker@example.com").roles("WORKER");
    private static final RequestPostProcessor OUTSIDER = user("rep.outsider@example.com").roles("WORKER");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private WorkerProfileRepository workerProfileRepository;
    @Autowired private JobRepository jobRepository;

    private User workerUser;
    private ClientProfile clientProfile;

    @BeforeEach
    void setUp() {
        workerUser = userRepository.save(User.builder()
                .name("Rep Worker").email("rep.worker@example.com").phone("9000000501")
                .passwordHash("x").role(Role.WORKER).build());
        workerProfileRepository.save(WorkerProfile.builder().user(workerUser).skills("Plumbing")
                .ratingAvg(new BigDecimal("4.80")).verificationStatus(VerificationStatus.VERIFIED).build());
        User outsider = userRepository.save(User.builder()
                .name("Rep Outsider").email("rep.outsider@example.com").phone("9000000502")
                .passwordHash("x").role(Role.WORKER).build());
        workerProfileRepository.save(WorkerProfile.builder().user(outsider)
                .ratingAvg(new BigDecimal("5.00")).verificationStatus(VerificationStatus.PENDING).build());
        clientProfile = clientProfileRepository.findByUser(
                userRepository.findByEmail("user@test.com").orElseThrow()).orElseThrow();
    }

    private Long job(JobStatus status, User worker, String lat, String lng) {
        return jobRepository.save(Job.builder().title("Leaky tap").client(clientProfile).worker(worker)
                .status(status)
                .locationLat(lat == null ? null : new BigDecimal(lat))
                .locationLng(lng == null ? null : new BigDecimal(lng))
                .build()).getId();
    }

    private org.springframework.test.web.servlet.ResultActions report(RequestPostProcessor who, String json)
            throws Exception {
        return mockMvc.perform(post("/api/jobs/reports").with(who)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void clientReportsTheWorkerOnTheirJobAndAnAdminResolvesIt() throws Exception {
        Long jobId = job(JobStatus.ASSIGNED, workerUser, null, null);

        report(CLIENT, """
                {"jobId": %d, "reason": "Asked to pay outside the app", "additionalDetails": "Wanted cash"}
                """.formatted(jobId)).andExpect(status().isOk());
        // A second open report about the same person is refused.
        report(CLIENT, "{\"jobId\": %d, \"reason\": \"Again\"}".formatted(jobId))
                .andExpect(status().isBadRequest());

        JsonNode reports = objectMapper.readTree(mockMvc.perform(get("/api/admin/fraud/reports")
                        .param("status", "OPEN").with(ADMIN))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode mine = null;
        for (JsonNode r : reports) {
            if (r.get("jobId").asLong() == jobId) mine = r;
        }
        assertThat(mine).isNotNull();
        assertThat(mine.get("reportedName").asText()).isEqualTo("Rep Worker");
        assertThat(mine.get("reporterName").asText()).isEqualTo(
                userRepository.findByEmail("user@test.com").orElseThrow().getName());
        assertThat(mine.get("reason").asText()).contains("Asked to pay outside the app").contains("Wanted cash");
        assertThat(mine.get("jobTitle").asText()).isEqualTo("Leaky tap");

        mockMvc.perform(put("/api/admin/fraud/reports/{id}/status", mine.get("id").asLong()).with(ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));
        mockMvc.perform(put("/api/admin/fraud/reports/{id}/status", mine.get("id").asLong()).with(ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BOGUS\"}"))
                .andExpect(status().isBadRequest());
        // Only admins manage reports.
        mockMvc.perform(get("/api/admin/fraud/reports").with(CLIENT)).andExpect(status().isForbidden());
    }

    @Test
    void reportsAreLimitedToPeopleOnTheJob() throws Exception {
        // Nobody has taken this job: the client has no one to report.
        Long openJob = job(JobStatus.OPEN, null, null, null);
        report(CLIENT, "{\"jobId\": %d, \"reason\": \"x\"}".formatted(openJob))
                .andExpect(status().isBadRequest());
        // But any worker may flag a suspicious open job (reporting its client).
        report(OUTSIDER, "{\"jobId\": %d, \"reason\": \"Fake or suspicious job\"}".formatted(openJob))
                .andExpect(status().isOk());

        // Someone else's job in progress: not visible, so not reportable.
        Long takenJob = job(JobStatus.IN_PROGRESS, workerUser, null, null);
        report(OUTSIDER, "{\"jobId\": %d, \"reason\": \"x\"}".formatted(takenJob))
                .andExpect(status().isNotFound());
        // Naming a user who isn't on the job is refused.
        report(CLIENT, "{\"jobId\": %d, \"reportedUserId\": %d, \"reason\": \"x\"}"
                .formatted(takenJob, userRepository.findByEmail("rep.outsider@example.com").orElseThrow().getId()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void heatmapCountsRealJobLocations() throws Exception {
        job(JobStatus.OPEN, null, "19.0760000", "72.8777000");
        job(JobStatus.OPEN, null, "19.0810000", "72.8790000");   // same ~11 km cell
        job(JobStatus.OPEN, null, "28.6139000", "77.2090000");

        JsonNode cells = objectMapper.readTree(mockMvc.perform(get("/api/admin/jobs/heatmap").with(ADMIN))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        long mumbai = 0, delhi = 0;
        for (JsonNode c : cells) {
            if (c.get("lat").asDouble() == 19.1 && c.get("lng").asDouble() == 72.9) mumbai = c.get("count").asLong();
            if (c.get("lat").asDouble() == 28.6 && c.get("lng").asDouble() == 77.2) delhi = c.get("count").asLong();
        }
        assertThat(mumbai).isEqualTo(2);
        assertThat(delhi).isEqualTo(1);
    }

    @Test
    void leaderboardListsOnlyVerifiedRatedWorkersAndUsersShowBans() throws Exception {
        job(JobStatus.COMPLETED, workerUser, null, null);
        JsonNode board = objectMapper.readTree(mockMvc.perform(get("/api/admin/workers/leaderboard").with(ADMIN))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        boolean sawWorker = false;
        for (JsonNode w : board) {
            assertThat(w.get("name").asText()).isNotEqualTo("Rep Outsider");   // 5.0 but not verified
            if (w.get("name").asText().equals("Rep Worker")) {
                sawWorker = true;
                assertThat(w.get("completedJobs").asLong()).isEqualTo(1);
            }
        }
        assertThat(sawWorker).isTrue();

        mockMvc.perform(post("/api/admin/users/{id}/ban", workerUser.getId()).with(ADMIN)).andExpect(status().isOk());
        JsonNode users = objectMapper.readTree(mockMvc.perform(get("/api/admin/users").with(ADMIN))
                .andReturn().getResponse().getContentAsString());
        for (JsonNode u : users) {
            if (u.get("id").asLong() == workerUser.getId()) assertThat(u.get("banned").asBoolean()).isTrue();
        }
    }
}
