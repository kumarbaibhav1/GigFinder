package com.gigfinder.controller;

import com.gigfinder.model.User;
import com.gigfinder.model.Wallet;
import com.gigfinder.repository.UserRepository;
import com.gigfinder.repository.WalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Acts as the client seeded by DataSeeder. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "user@test.com", roles = "CLIENT")
class WalletControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    private User client;

    @BeforeEach
    void giveClientABalance() {
        client = userRepository.findByEmail("user@test.com").orElseThrow();
        walletRepository.save(Wallet.builder()
                .user(client)
                .balance(new BigDecimal("500.00"))
                .createdAt(LocalDateTime.now())
                .build());
    }

    @Test
    void addMoneyIsRefusedWithoutAPaymentGateway() throws Exception {
        post("/api/wallet/add-money", "{\"amount\":1000000,\"paymentMethod\":\"UPI\"}")
                .andExpect(status().isNotImplemented());

        assertEquals(0, new BigDecimal("500.00").compareTo(balance()));
    }

    @Test
    void withdrawAcceptsWholeNumberAmounts() throws Exception {
        post("/api/wallet/withdraw", "{\"amount\":100,\"bankAccount\":\"123456789012\","
                + "\"ifsc\":\"HDFC0001234\",\"accountHolder\":\"Test Client\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newBalance").value(400.0))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("****9012")))
                .andExpect(jsonPath("$.transaction.status").value("PENDING"))
                .andExpect(jsonPath("$.transaction.payoutAccount").value("Bank ****9012 (HDFC0001234)"));
    }

    @Test
    void withdrawRejectsOverdraft() throws Exception {
        post("/api/wallet/withdraw", "{\"amount\":500.01,\"bankAccount\":\"123456789012\","
                + "\"ifsc\":\"HDFC0001234\",\"accountHolder\":\"Test Client\"}")
                .andExpect(status().isBadRequest());

        assertEquals(0, new BigDecimal("500.00").compareTo(balance()));
    }

    @Test
    void withdrawRequiresBankAccount() throws Exception {
        post("/api/wallet/withdraw", "{\"amount\":10}")
                .andExpect(status().isBadRequest());
    }

    private BigDecimal balance() {
        return walletRepository.findByUser(client).orElseThrow().getBalance();
    }

    private ResultActions post(String url, String body) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
