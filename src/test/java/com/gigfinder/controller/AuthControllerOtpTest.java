package com.gigfinder.controller;

import com.gigfinder.service.OtpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Uses the accounts seeded by DataSeeder: admin 7000000000, client 7000000001. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthControllerOtpTest {

    private static final String ADMIN_PHONE = "7000000000";
    private static final String CLIENT_PHONE = "7000000001";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OtpService otpService;

    @BeforeEach
    void everyCodeIsCorrect() {
        // Isolates the controller's own checks from code generation.
        when(otpService.verifyOtp(anyString(), anyString())).thenReturn(true);
    }

    @Test
    void sendOtpNeverReturnsTheCode() throws Exception {
        sendOtp(CLIENT_PHONE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otp").doesNotExist());
        verify(otpService).generateOtp(CLIENT_PHONE);
    }

    @Test
    void sendOtpLooksTheSameForUnknownAndAdminNumbers() throws Exception {
        sendOtp("9123456789").andExpect(status().isOk());
        sendOtp(ADMIN_PHONE).andExpect(status().isOk());

        verify(otpService, never()).generateOtp(anyString());
    }

    @Test
    void sendOtpReportsCooldown() throws Exception {
        doThrow(new OtpService.OtpCooldownException()).when(otpService).generateOtp(CLIENT_PHONE);

        sendOtp(CLIENT_PHONE).andExpect(status().isTooManyRequests());
    }

    @Test
    void otpLoginIsRefusedForAdmins() throws Exception {
        verifyOtp(ADMIN_PHONE)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.token").doesNotExist());
    }

    @Test
    void otpLoginDoesNotCreateAccounts() throws Exception {
        verifyOtp("9123456789").andExpect(status().isUnauthorized());
    }

    @Test
    void otpLoginWorksForClients() throws Exception {
        verifyOtp(CLIENT_PHONE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value("user@test.com"));
    }

    @Test
    void wrongCodeIsRejected() throws Exception {
        when(otpService.verifyOtp(anyString(), anyString())).thenReturn(false);

        verifyOtp(CLIENT_PHONE).andExpect(status().isUnauthorized());
    }

    private ResultActions sendOtp(String phone) throws Exception {
        return mockMvc.perform(post("/api/auth/send-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"phoneNumber\":\"%s\"}".formatted(phone)));
    }

    private ResultActions verifyOtp(String phone) throws Exception {
        return mockMvc.perform(post("/api/auth/verify-otp")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"phoneNumber\":\"%s\",\"otp\":\"123456\"}".formatted(phone)));
    }
}
