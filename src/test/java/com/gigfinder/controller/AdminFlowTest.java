package com.gigfinder.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gigfinder.model.ClientProfile;
import com.gigfinder.model.Job;
import com.gigfinder.model.Payment;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.JobStatus;
import com.gigfinder.model.enums.PaymentStatus;
import com.gigfinder.repository.ClientProfileRepository;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.PaymentRepository;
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

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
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
    @Autowired private PaymentRepository paymentRepository;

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

        // Not in the public directory until approved; afterwards visible without signing in,
        // and without identity documents.
        mockMvc.perform(get("/api/workers/{id}", workerProfileId)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/admin/workers/{id}/approve", workerProfileId).with(ADMIN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/workers/{id}", workerProfileId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New Worker"))
                .andExpect(jsonPath("$.verificationStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.aadhaarNumber").doesNotExist());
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
    void dashboardReportsRealRevenueActiveJobsAndJobsPerDay() throws Exception {
        JsonNode before = dashboard();

        User clientUser = userRepository.findByEmail("user@test.com").orElseThrow();
        User payee = userRepository.findByEmail("admin@test.com").orElseThrow(); // any user will do here
        ClientProfile profile = clientProfileRepository.findByUser(clientUser).orElseThrow();
        Job inProgress = jobRepository.save(Job.builder().title("Paint wall").client(profile)
                .status(JobStatus.IN_PROGRESS).build());
        Job open = jobRepository.save(Job.builder().title("Fix tap").client(profile)
                .status(JobStatus.OPEN).build());
        paymentRepository.save(Payment.builder().job(inProgress).client(clientUser).worker(payee)
                .amount(new BigDecimal("499.50")).status(PaymentStatus.COMPLETED).build());
        paymentRepository.save(Payment.builder().job(open).client(clientUser).worker(payee)
                .amount(new BigDecimal("1000.00")).status(PaymentStatus.PENDING).build());

        JsonNode after = dashboard();
        // Only the completed payment counts as revenue; only the IN_PROGRESS job is active.
        assertThat(after.get("totalRevenue").decimalValue()
                .subtract(before.get("totalRevenue").decimalValue())).isEqualByComparingTo("499.50");
        assertThat(after.get("activeJobs").asLong() - before.get("activeJobs").asLong()).isEqualTo(1);

        JsonNode series = after.get("timeseries");
        assertThat(series).hasSize(14);
        assertThat(series.get(13).get("date").asText()).isEqualTo(LocalDate.now().toString());
        assertThat(series.get(13).get("jobs").asLong()
                - before.get("timeseries").get(13).get("jobs").asLong()).isEqualTo(2);
    }

    private JsonNode dashboard() throws Exception {
        return objectMapper.readTree(mockMvc.perform(get("/api/admin/dashboard").with(ADMIN))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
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
