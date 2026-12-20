package com.gigfinder.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A server without a payment gateway or payout key says so instead of pretending. */
@SpringBootTest(properties = {
        "app.payments.simulated-gateway-enabled=false",
        "app.payouts.encryption-key="
})
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "user@test.com", roles = "CLIENT")
class PaymentsSwitchedOffTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private com.gigfinder.repository.UserRepository userRepository;
    @Autowired private com.gigfinder.repository.ClientProfileRepository clientProfileRepository;
    @Autowired private com.gigfinder.repository.JobRepository jobRepository;

    @Test
    void gatewayIsReportedMissingAndPayingIsA501() throws Exception {
        mockMvc.perform(get("/api/payments/gateway"))
                .andExpect(jsonPath("$.available").value(false));
        var client = userRepository.findByEmail("user@test.com").orElseThrow();
        var worker = userRepository.save(com.gigfinder.model.User.builder().name("Off Worker")
                .email("off.worker@example.com").phone("9000000701").passwordHash("x")
                .role(com.gigfinder.model.enums.Role.WORKER).build());
        Long jobId = jobRepository.save(com.gigfinder.model.Job.builder().title("Done job")
                .client(clientProfileRepository.findByUser(client).orElseThrow()).worker(worker)
                .status(com.gigfinder.model.enums.JobStatus.COMPLETED).build()).getId();

        mockMvc.perform(post("/api/payments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":%d,\"paymentMethod\":\"UPI\",\"amount\":10}".formatted(jobId)))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.error").value("Online payment is not available yet: no payment gateway is set up"));
    }

    @Test
    void withdrawalsAreA501WithoutAnEncryptionKey() throws Exception {
        mockMvc.perform(post("/api/wallet/withdraw").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"upiId\":\"someone@okaxis\"}"))
                .andExpect(status().isNotImplemented());
    }
}
