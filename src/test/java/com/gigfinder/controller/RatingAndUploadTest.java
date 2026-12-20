package com.gigfinder.controller;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A completed job between the seeded client and a new worker, plus an unrelated client. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RatingAndUploadTest {

    private static final RequestPostProcessor CLIENT = user("user@test.com").roles("CLIENT");
    private static final RequestPostProcessor WORKER = user("rated.worker@example.com").roles("WORKER");
    private static final RequestPostProcessor OUTSIDER = user("outsider@example.com").roles("CLIENT");

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private WorkerProfileRepository workerProfileRepository;
    @Autowired private JobRepository jobRepository;

    private Long jobId;
    private Long workerProfileId;

    @BeforeEach
    void setUp() {
        User workerUser = userRepository.save(User.builder().name("Rated Worker")
                .email("rated.worker@example.com").phone("9000000555").passwordHash("x").role(Role.WORKER).build());
        workerProfileId = workerProfileRepository.save(WorkerProfile.builder()
                .user(workerUser).verificationStatus(VerificationStatus.VERIFIED).build()).getId();
        userRepository.save(User.builder().name("Outsider")
                .email("outsider@example.com").phone("9000000666").passwordHash("x").role(Role.CLIENT).build());

        User client = userRepository.findByEmail("user@test.com").orElseThrow();
        ClientProfile clientProfile = clientProfileRepository.findByUser(client).orElseThrow();
        jobId = jobRepository.save(Job.builder().title("Fix fan").client(clientProfile)
                .worker(workerUser).status(JobStatus.COMPLETED).build()).getId();
    }

    @Test
    void clientRatesOnceAndTheAverageIsExact() throws Exception {
        rate(CLIENT, 4).andExpect(status().isOk());
        rate(CLIENT, 1).andExpect(status().isBadRequest());

        WorkerProfile worker = workerProfileRepository.findById(workerProfileId).orElseThrow();
        assertEquals(0, new BigDecimal("4.00").compareTo(worker.getRatingAvg()),
                "one 4-star rating must average 4.00, not count twice");
    }

    @Test
    void bothRatingEndpointsShareTheOneRatingRule() throws Exception {
        rate(CLIENT, 5).andExpect(status().isOk());
        mockMvc.perform(post("/api/ratings/job/{id}", jobId).with(CLIENT)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"score\":3}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void workerCanRateTheClientButOutsidersCannotRate() throws Exception {
        rate(WORKER, 5).andExpect(status().isOk());
        rate(OUTSIDER, 1).andExpect(status().isForbidden());
    }

    @Test
    void uploadsAreLimitedToOwnersAndSafeFileTypes() throws Exception {
        MockMultipartFile photo = new MockMultipartFile("file", "proof.png", "image/png", new byte[]{1, 2, 3});
        MockMultipartFile script = new MockMultipartFile("file", "evil.html", "text/html", new byte[]{1});

        mockMvc.perform(multipart("/api/upload/job-proof").file(photo).param("jobId", jobId.toString()).with(OUTSIDER))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/upload/job-image").file(photo).param("jobId", jobId.toString()).with(WORKER))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/upload/document").file(photo)
                        .param("workerId", workerProfileId.toString()).param("documentType", "OTHER").with(OUTSIDER))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/upload/job-image").file(script).param("jobId", jobId.toString()).with(CLIENT))
                .andExpect(status().isBadRequest());
    }

    private ResultActions rate(RequestPostProcessor who, int score) throws Exception {
        return mockMvc.perform(post("/api/jobs/{id}/rating", jobId).with(who)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":%d,\"comment\":\"ok\"}".formatted(score)));
    }
}
