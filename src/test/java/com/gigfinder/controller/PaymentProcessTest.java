package com.gigfinder.controller;

import com.gigfinder.model.ClientProfile;
import com.gigfinder.model.Job;
import com.gigfinder.model.Payment;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.JobStatus;
import com.gigfinder.model.enums.PaymentStatus;
import com.gigfinder.model.enums.Role;
import com.gigfinder.repository.ClientProfileRepository;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.PaymentRepository;
import com.gigfinder.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A pending payment owed by the seeded client (user@test.com) to a new worker. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentProcessTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private PaymentRepository paymentRepository;

    private Long paymentId;

    @BeforeEach
    void createPendingPayment() {
        User client = userRepository.findByEmail("user@test.com").orElseThrow();
        ClientProfile clientProfile = clientProfileRepository.findByUser(client).orElseThrow();
        User worker = userRepository.save(User.builder()
                .name("Pay Worker").email("pay.worker@example.com").phone("9000000111")
                .passwordHash("x").role(Role.WORKER).build());
        userRepository.save(User.builder()
                .name("Other Client").email("other.client@example.com").phone("9000000222")
                .passwordHash("x").role(Role.CLIENT).build());

        Job job = jobRepository.save(Job.builder()
                .title("Fix tap").client(clientProfile).worker(worker)
                .status(JobStatus.COMPLETED).build());

        paymentId = paymentRepository.save(Payment.builder()
                .job(job).client(client).worker(worker)
                .amount(new BigDecimal("300.00"))
                .status(PaymentStatus.PENDING)
                .paymentMethod("UPI")
                .transactionId("TXN_TEST")
                .build()).getId();
    }

    @Test
    @WithMockUser(username = "other.client@example.com", roles = "CLIENT")
    void anotherUserCannotProcessThePayment() throws Exception {
        process().andExpect(status().isBadRequest());

        assertEquals(PaymentStatus.PENDING, statusOfPayment());
    }

    @Test
    @WithMockUser(username = "pay.worker@example.com", roles = "WORKER")
    void theWorkerCannotMarkTheirOwnPaymentPaid() throws Exception {
        process().andExpect(status().isBadRequest());

        assertEquals(PaymentStatus.PENDING, statusOfPayment());
    }

    @Test
    @WithMockUser(username = "user@test.com", roles = "CLIENT")
    void theClientCanProcessItOnce() throws Exception {
        process()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        process().andExpect(status().isBadRequest());
    }

    private ResultActions process() throws Exception {
        return mockMvc.perform(put("/api/payments/{id}/process", paymentId));
    }

    private PaymentStatus statusOfPayment() {
        return paymentRepository.findById(paymentId).orElseThrow().getStatus();
    }
}
