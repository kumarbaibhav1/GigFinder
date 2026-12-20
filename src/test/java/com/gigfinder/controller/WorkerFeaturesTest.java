package com.gigfinder.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gigfinder.model.ClientProfile;
import com.gigfinder.model.User;
import com.gigfinder.model.WorkerProfile;
import com.gigfinder.model.enums.Role;
import com.gigfinder.model.enums.VerificationStatus;
import com.gigfinder.repository.ClientProfileRepository;
import com.gigfinder.repository.NotificationRepository;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Instant Hire, worker verification documents, and finding workers near a client. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WorkerFeaturesTest {

    private static final RequestPostProcessor ADMIN = user("admin@test.com").roles("ADMIN");
    private static final RequestPostProcessor CLIENT = user("user@test.com").roles("CLIENT");
    private static final RequestPostProcessor NEAR = user("near.worker@example.com").roles("WORKER");
    private static final RequestPostProcessor NEW = user("new.applicant@example.com").roles("WORKER");

    // Bandra, Mumbai and a point ~3 km away; Pune is ~120 km away.
    private static final String JOB_LAT = "19.0596", JOB_LNG = "72.8295";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private WorkerProfileRepository workerProfileRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private NotificationRepository notificationRepository;

    private User nearWorker, farWorker, unverifiedWorker, applicant;

    private User worker(String name, String email, String phone, VerificationStatus status,
                        String lat, String lng, String skills) {
        User u = userRepository.save(User.builder().name(name).email(email).phone(phone)
                .passwordHash("x").role(Role.WORKER).build());
        workerProfileRepository.save(WorkerProfile.builder().user(u).verificationStatus(status)
                .skills(skills).radiusKm(10).isAvailable(true)
                .locationLat(lat == null ? null : new BigDecimal(lat))
                .locationLng(lng == null ? null : new BigDecimal(lng)).build());
        return u;
    }

    @BeforeEach
    void setUp() {
        nearWorker = worker("Near Worker", "near.worker@example.com", "9000000801",
                VerificationStatus.VERIFIED, "19.0760", "72.8777", "Plumbing");
        farWorker = worker("Far Worker", "far.worker@example.com", "9000000802",
                VerificationStatus.VERIFIED, "18.5204", "73.8567", "Plumbing");
        unverifiedWorker = worker("Unverified Worker", "unverified.worker@example.com", "9000000803",
                VerificationStatus.PENDING, "19.0600", "72.8300", "Plumbing");
        applicant = worker("New Applicant", "new.applicant@example.com", "9000000804",
                VerificationStatus.PENDING_BASIC, null, null, null);
    }

    private long notificationsFor(User u, String title) {
        return notificationRepository.findAll().stream()
                .filter(n -> n.getUser().getId().equals(u.getId()) && n.getTitle().equals(title)).count();
    }

    @Test
    void urgentJobAlertsOnlyAvailableVerifiedWorkersInRange() throws Exception {
        JsonNode job = objectMapper.readTree(mockMvc.perform(post("/api/jobs").with(CLIENT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Burst pipe","budget":900,"locationLat":%s,"locationLng":%s,"urgent":true}
                                """.formatted(JOB_LAT, JOB_LNG)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.urgent").value(true))
                .andReturn().getResponse().getContentAsString());

        assertThat(job.get("alertedWorkers").asInt()).isEqualTo(1);
        assertThat(notificationsFor(nearWorker, "Urgent job near you")).isEqualTo(1);
        assertThat(notificationsFor(farWorker, "Urgent job near you")).isZero();
        assertThat(notificationsFor(unverifiedWorker, "Urgent job near you")).isZero();

        // A normal job posted later still comes after the urgent one in the worker's feed.
        mockMvc.perform(post("/api/jobs").with(CLIENT).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Paint door\",\"locationLat\":%s,\"locationLng\":%s}".formatted(JOB_LAT, JOB_LNG)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.urgent").value(false));
        mockMvc.perform(get("/api/jobs/worker/nearby").with(NEAR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Burst pipe"))
                .andExpect(jsonPath("$[0].urgent").value(true));
    }

    @Test
    void verificationNeedsDocumentsAndAdminsCanOpenThem() throws Exception {
        mockMvc.perform(put("/api/workers/verification").with(NEW).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"aadhaarNumber\":\"123412341234\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Upload your Aadhaar card and an address proof first"));

        String aadhaarUrl = upload("AADHAAR_CARD");
        upload("ADDRESS_PROOF");
        mockMvc.perform(get("/api/workers/me/documents").with(NEW))
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(put("/api/workers/verification").with(NEW).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"aadhaarNumber\":\"1234\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/workers/verification").with(NEW).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"aadhaarNumber\":\"1234 1234 1234\",\"panNumber\":\"abcde1234f\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("PENDING_FULL"))
                .andExpect(jsonPath("$.aadhaarNumber").value(org.hamcrest.Matchers.endsWith("1234")))
                .andExpect(jsonPath("$.aadhaarNumber").value(org.hamcrest.Matchers.not("123412341234")));

        String name = aadhaarUrl.substring(aadhaarUrl.lastIndexOf('/') + 1);
        mockMvc.perform(get("/api/files/{name}", name).with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
        mockMvc.perform(get("/api/files/{name}", name).with(NEW)).andExpect(status().isOk());
        // Another worker, or a client, can't.
        mockMvc.perform(get("/api/files/{name}", name).with(NEAR)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/files/{name}", name).with(CLIENT)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/files/{name}", "../../pom.xml").with(ADMIN)).andExpect(status().is4xxClientError());
    }

    private String upload(String type) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "doc.png", "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G'});
        String body = mockMvc.perform(multipart("/api/upload/document").file(file)
                        .param("documentType", type).with(NEW))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("fileUrl").asText();
    }

    @Test
    void nearMeListsOnlyAvailableVerifiedWorkersInRadius() throws Exception {
        JsonNode workers = objectMapper.readTree(mockMvc.perform(get("/api/workers/available")
                        .param("latitude", JOB_LAT).param("longitude", JOB_LNG).param("radiusKm", "10"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(workers).extracting(w -> w.get("name").asText())
                .contains("Near Worker")
                .doesNotContain("Far Worker", "Unverified Worker");
    }

    @Test
    void bannedWorkersAreNotListedOrAlerted() throws Exception {
        nearWorker.setBanned(true);
        userRepository.save(nearWorker);
        Long profileId = workerProfileRepository.findByUser(nearWorker).orElseThrow().getId();

        JsonNode all = objectMapper.readTree(mockMvc.perform(get("/api/workers"))
                .andReturn().getResponse().getContentAsString());
        assertThat(all).extracting(w -> w.get("name").asText())
                .doesNotContain("Near Worker", "Unverified Worker", "New Applicant");
        JsonNode nearby = objectMapper.readTree(mockMvc.perform(get("/api/workers/available")
                        .param("latitude", JOB_LAT).param("longitude", JOB_LNG).param("radiusKm", "10"))
                .andReturn().getResponse().getContentAsString());
        assertThat(nearby).extracting(w -> w.get("name").asText()).doesNotContain("Near Worker");
        mockMvc.perform(get("/api/workers/{id}", profileId)).andExpect(status().isNotFound());

        JsonNode job = objectMapper.readTree(mockMvc.perform(post("/api/jobs").with(CLIENT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Leak\",\"urgent\":true,\"locationLat\":%s,\"locationLng\":%s}".formatted(JOB_LAT, JOB_LNG)))
                .andReturn().getResponse().getContentAsString());
        assertThat(job.get("alertedWorkers").asInt()).isZero();
    }

    @Test
    void workersCanGoOfflineAndUpdateTheirServiceArea() throws Exception {
        mockMvc.perform(put("/api/workers/availability").with(NEAR).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isAvailable\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAvailable").value(false));
        mockMvc.perform(post("/api/workers").with(NEAR).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"radiusKm\":25,\"skills\":\"Plumbing, Electrical\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.radiusKm").value(25));
        // Offline workers aren't alerted.
        JsonNode job = objectMapper.readTree(mockMvc.perform(post("/api/jobs").with(CLIENT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Leak\",\"urgent\":true,\"locationLat\":%s,\"locationLng\":%s}".formatted(JOB_LAT, JOB_LNG)))
                .andReturn().getResponse().getContentAsString());
        assertThat(job.get("alertedWorkers").asInt()).isZero();
    }
}
