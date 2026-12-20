package com.gigfinder.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gigfinder.model.ClientProfile;
import com.gigfinder.model.Job;
import com.gigfinder.model.User;
import com.gigfinder.model.enums.JobStatus;
import com.gigfinder.model.enums.Role;
import com.gigfinder.repository.ClientProfileRepository;
import com.gigfinder.repository.JobRepository;
import com.gigfinder.repository.NotificationRepository;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.repository.WalletTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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

/**
 * Client pays for a finished job (test-mode gateway in dev) -> the worker's wallet is credited
 * -> the worker asks for a payout -> an admin sends it (or rejects it and the money comes back).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MoneyFlowTest {

    private static final RequestPostProcessor ADMIN = user("admin@test.com").roles("ADMIN");
    private static final RequestPostProcessor CLIENT = user("user@test.com").roles("CLIENT");
    private static final RequestPostProcessor WORKER = user("money.worker@example.com").roles("WORKER");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private ClientProfileRepository clientProfileRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private WalletTransactionRepository transactionRepository;
    @Autowired private NotificationRepository notificationRepository;

    private User worker;
    private ClientProfile clientProfile;

    @BeforeEach
    void setUp() {
        worker = userRepository.save(User.builder().name("Money Worker").email("money.worker@example.com")
                .phone("9000000601").passwordHash("x").role(Role.WORKER).build());
        clientProfile = clientProfileRepository.findByUser(
                userRepository.findByEmail("user@test.com").orElseThrow()).orElseThrow();
    }

    private Long job(JobStatus status) {
        return jobRepository.save(Job.builder().title("Fix fan").client(clientProfile).worker(worker)
                .budget(new BigDecimal("750.00")).status(status).build()).getId();
    }

    private ResultActions json(MockHttpServletRequestBuilder request, RequestPostProcessor who, String body)
            throws Exception {
        return mockMvc.perform(request.with(who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode read(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private JsonNode pay(Long jobId, String amount) throws Exception {
        JsonNode payment = read(json(post("/api/payments"), CLIENT,
                "{\"jobId\":%d,\"paymentMethod\":\"UPI\",\"amount\":%s}".formatted(jobId, amount))
                .andExpect(status().isOk()));
        return read(mockMvc.perform(put("/api/payments/{id}/process", payment.get("id").asLong()).with(CLIENT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED")));
    }

    private BigDecimal balance(RequestPostProcessor who) throws Exception {
        return read(mockMvc.perform(get("/api/wallet/balance").with(who)).andExpect(status().isOk()))
                .get("balance").decimalValue();
    }

    @Test
    void paymentCreditsTheWorkerAndShowsInTheirHistory() throws Exception {
        mockMvc.perform(get("/api/payments/gateway").with(CLIENT))
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.mode").value("TEST"));

        JsonNode payment = pay(job(JobStatus.COMPLETED), "750.00");

        assertThat(balance(WORKER)).isEqualByComparingTo("750.00");
        JsonNode history = read(mockMvc.perform(get("/api/wallet/transactions").with(WORKER))).get("transactions");
        assertThat(history).hasSize(1);
        assertThat(history.get(0).get("type").asText()).isEqualTo("JOB_EARNING");
        assertThat(history.get(0).get("balanceAfter").decimalValue()).isEqualByComparingTo("750.00");
        assertThat(history.get(0).get("description").asText()).contains("Fix fan");
        assertThat(notificationRepository.findAll()).anyMatch(n ->
                n.getUser().getId().equals(worker.getId()) && n.getTitle().equals("Payment received"));

        // Settling again changes nothing.
        mockMvc.perform(put("/api/payments/{id}/process", payment.get("id").asLong()).with(CLIENT))
                .andExpect(status().isBadRequest());
        assertThat(balance(WORKER)).isEqualByComparingTo("750.00");
        // The worker sees the payment in their payment history.
        mockMvc.perform(get("/api/payments/worker").with(WORKER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].amount").value(750.0));
    }

    @Test
    void jobsArePaidOnlyOnceFinished() throws Exception {
        json(post("/api/payments"), CLIENT, "{\"jobId\":%d,\"paymentMethod\":\"UPI\",\"amount\":100}"
                .formatted(job(JobStatus.IN_PROGRESS)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("You can pay once the job is completed"));
    }

    @Test
    void workerWithdrawsAndAnAdminSendsTheMoney() throws Exception {
        pay(job(JobStatus.COMPLETED), "750.00");

        JsonNode withdrawal = read(json(post("/api/wallet/withdraw"), WORKER,
                "{\"amount\":500,\"upiId\":\"money.worker@okhdfc\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction.status").value("PENDING"))
                .andExpect(jsonPath("$.transaction.payoutAccount").value("UPI mo***@okhdfc")))
                .get("transaction");
        assertThat(balance(WORKER)).isEqualByComparingTo("250.00");
        // Stored encrypted, not in clear text.
        assertThat(transactionRepository.findById(withdrawal.get("id").asLong()).orElseThrow()
                .getPayoutAccountEncrypted()).doesNotContain("money.worker");

        JsonNode queue = read(mockMvc.perform(get("/api/admin/payouts").with(ADMIN)).andExpect(status().isOk()));
        JsonNode request = null;
        for (JsonNode r : queue) {
            if (r.get("id").asLong() == withdrawal.get("id").asLong()) request = r;
        }
        assertThat(request).isNotNull();
        assertThat(request.get("destination").asText()).isEqualTo("UPI: money.worker@okhdfc");
        assertThat(request.get("userName").asText()).isEqualTo("Money Worker");

        // Workers can't see or settle the payout queue.
        mockMvc.perform(get("/api/admin/payouts").with(WORKER)).andExpect(status().isForbidden());

        json(post("/api/admin/payouts/{id}/paid", withdrawal.get("id").asLong()), ADMIN, "{\"reference\":\"\"}")
                .andExpect(status().isBadRequest());
        json(post("/api/admin/payouts/{id}/paid", withdrawal.get("id").asLong()), ADMIN,
                "{\"reference\":\"UTR123456789\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.processedBy").isNotEmpty());
        // Not twice, and not rejected afterwards.
        json(post("/api/admin/payouts/{id}/reject", withdrawal.get("id").asLong()), ADMIN, "{\"reason\":\"x\"}")
                .andExpect(status().isBadRequest());
        assertThat(balance(WORKER)).isEqualByComparingTo("250.00");

        JsonNode history = read(mockMvc.perform(get("/api/wallet/transactions").with(WORKER))).get("transactions");
        assertThat(history.get(0).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(history.get(0).get("note").asText()).contains("UTR123456789");
    }

    @Test
    void rejectedWithdrawalIsRefunded() throws Exception {
        pay(job(JobStatus.COMPLETED), "300.00");
        long id = read(json(post("/api/wallet/withdraw"), WORKER,
                "{\"amount\":300,\"accountHolder\":\"Money Worker\",\"accountNumber\":\"001234567890\",\"ifsc\":\"sbin0001234\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction.payoutAccount").value("Bank ****7890 (SBIN0001234)")))
                .get("transaction").get("id").asLong();
        assertThat(balance(WORKER)).isEqualByComparingTo("0.00");

        mockMvc.perform(get("/api/admin/payouts").with(ADMIN))
                .andExpect(jsonPath("$[?(@.id == %d)].destination".formatted(id))
                        .value("Bank: Money Worker, A/C 001234567890, IFSC SBIN0001234"));
        json(post("/api/admin/payouts/{id}/reject", id), ADMIN, "{\"reason\":\"Account name does not match\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        assertThat(balance(WORKER)).isEqualByComparingTo("300.00");
        JsonNode history = read(mockMvc.perform(get("/api/wallet/transactions").with(WORKER))).get("transactions");
        assertThat(history.get(0).get("type").asText()).isEqualTo("REFUND");
        assertThat(history.get(0).get("balanceAfter").decimalValue()).isEqualByComparingTo("300.00");
    }

    @Test
    void badPayoutDetailsAreRejected() throws Exception {
        pay(job(JobStatus.COMPLETED), "100.00");
        json(post("/api/wallet/withdraw"), WORKER,
                "{\"amount\":50,\"accountHolder\":\"A\",\"accountNumber\":\"001234567890\",\"ifsc\":\"BAD\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid IFSC code"));
        json(post("/api/wallet/withdraw"), WORKER, "{\"amount\":50,\"upiId\":\"not-a-upi\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid UPI id"));
        json(post("/api/wallet/withdraw"), WORKER,
                "{\"amount\":50,\"accountHolder\":\"A\",\"accountNumber\":\"12ab\",\"ifsc\":\"SBIN0001234\"}")
                .andExpect(status().isBadRequest());
        assertThat(balance(WORKER)).isEqualByComparingTo("100.00");
    }
}
