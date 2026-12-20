package com.gigfinder.controller;

import com.gigfinder.model.User;
import com.gigfinder.model.WorkerProfile;
import com.gigfinder.model.enums.Role;
import com.gigfinder.model.enums.VerificationStatus;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.repository.WorkerProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WorkerControllerTest {

    private static final String WORKER_EMAIL = "leak.worker@example.com";
    private static final String WORKER_PHONE = "9000000333";
    private static final String AADHAAR = "123412341234";
    private static final String PAN = "ABCDE1234F";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private WorkerProfileRepository workerProfileRepository;

    private WorkerProfile profile;

    @BeforeEach
    void createWorker() {
        User user = userRepository.save(User.builder()
                .name("Leak Worker").email(WORKER_EMAIL).phone(WORKER_PHONE)
                .passwordHash("$2a$10$secret-hash-value").role(Role.WORKER).build());
        profile = workerProfileRepository.save(WorkerProfile.builder()
                .user(user).skills("plumbing")
                .verificationStatus(VerificationStatus.PENDING)
                .aadhaarNumber(AADHAAR).panNumber(PAN).address("12 Private Lane")
                .build());
    }

    @Test
    void publicListShowsNoPrivateData() throws Exception {
        // The public list only shows verified workers.
        profile.setVerificationStatus(VerificationStatus.VERIFIED);
        workerProfileRepository.save(profile);
        mockMvc.perform(get("/api/workers"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Leak Worker")))
                .andExpect(content().string(not(containsString("secret-hash-value"))))
                .andExpect(content().string(not(containsString("passwordHash"))))
                .andExpect(content().string(not(containsString(WORKER_EMAIL))))
                .andExpect(content().string(not(containsString(WORKER_PHONE))))
                .andExpect(content().string(not(containsString(AADHAAR))))
                .andExpect(content().string(not(containsString(PAN))))
                .andExpect(content().string(not(containsString("12 Private Lane"))));
    }

    @Test
    @WithMockUser(username = WORKER_EMAIL, roles = "WORKER")
    void ownProfileMasksIdentityNumbers() throws Exception {
        mockMvc.perform(get("/api/workers/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(WORKER_EMAIL))
                .andExpect(jsonPath("$.aadhaarNumber").value("********1234"))
                .andExpect(jsonPath("$.panNumber").value("******234F"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    @WithMockUser(username = WORKER_EMAIL, roles = "WORKER")
    void workerCannotVerifyThemselves() throws Exception {
        mockMvc.perform(post("/api/workers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skills":"electrical","verificationStatus":"VERIFIED",
                                 "ratingAvg":5,"id":1,"user":{"id":1}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills").value("electrical"))
                .andExpect(jsonPath("$.verificationStatus").value("PENDING"));

        WorkerProfile saved = workerProfileRepository.findById(profile.getId()).orElseThrow();
        assertEquals(VerificationStatus.PENDING, saved.getVerificationStatus());
        assertEquals(WORKER_EMAIL, saved.getUser().getEmail());
    }

    @Test
    @WithMockUser(username = "user@test.com", roles = "CLIENT")
    void clientsCannotCreateWorkerProfiles() throws Exception {
        mockMvc.perform(post("/api/workers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skills\":\"anything\"}"))
                .andExpect(status().isForbidden());
    }
}
