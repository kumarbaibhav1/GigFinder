package com.gigfinder.controller;

import com.gigfinder.model.enums.ContactMessageStatus;
import com.gigfinder.repository.ContactMessageRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The Contact page's messages reach the admins, with limits against flooding. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ContactMessagesTest {

    private static final RequestPostProcessor ADMIN = user("admin@test.com").roles("ADMIN");
    private static final String MESSAGE = """
            {"name":"Asha","email":"asha@example.com","subject":"Payment question","message":"How do I pay in cash?"}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private ContactMessageRepository repository;

    // The rate limit counts per address, and its counts outlive a test: give each test its own.
    private static RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    @Test
    void anyoneCanSendAMessageAndAdminsHandleIt() throws Exception {
        String id = mockMvc.perform(post("/api/contact").with(from("10.1.0.1"))
                        .contentType(MediaType.APPLICATION_JSON).content(MESSAGE))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1");

        mockMvc.perform(get("/api/admin/contact-messages").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].subject").value("Payment question"))
                .andExpect(jsonPath("$[0].email").value("asha@example.com"))
                .andExpect(jsonPath("$[0].status").value("NEW"));
        mockMvc.perform(get("/api/admin/contact-messages/count").with(ADMIN))
                .andExpect(jsonPath("$.new").value(1));

        mockMvc.perform(put("/api/admin/contact-messages/{id}/status", id).with(ADMIN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"HANDLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HANDLED"))
                .andExpect(jsonPath("$.handledAt").exists());
        mockMvc.perform(get("/api/admin/contact-messages").with(ADMIN))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/admin/contact-messages").param("status", "ALL").with(ADMIN))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void onlyAdminsCanReadMessages() throws Exception {
        mockMvc.perform(get("/api/admin/contact-messages")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/contact-messages").with(user("user@test.com").roles("CLIENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidMessagesAreRejectedWithAReason() throws Exception {
        mockMvc.perform(post("/api/contact").with(from("10.1.0.2")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Asha\",\"email\":\"not-an-email\",\"subject\":\"Hi\",\"message\":\"Hello\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Please enter a valid email address"));
        mockMvc.perform(post("/api/contact").with(from("10.1.0.2")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Asha\",\"email\":\"asha@example.com\",\"subject\":\"Hi\",\"message\":\"%s\"}"
                                .formatted("x".repeat(5001))))
                .andExpect(status().isBadRequest());
        assertThat(repository.count()).isZero();
    }

    @Test
    void oneAddressCanSendOnlyAFewMessagesAnHour() throws Exception {
        for (int i = 0; i < ContactController.MESSAGES_PER_HOUR; i++) {
            mockMvc.perform(post("/api/contact").with(from("10.1.0.3"))
                            .contentType(MediaType.APPLICATION_JSON).content(MESSAGE))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/api/contact").with(from("10.1.0.3"))
                        .contentType(MediaType.APPLICATION_JSON).content(MESSAGE))
                .andExpect(status().isTooManyRequests());
        // Someone else isn't affected.
        mockMvc.perform(post("/api/contact").with(from("10.1.0.4"))
                        .contentType(MediaType.APPLICATION_JSON).content(MESSAGE))
                .andExpect(status().isCreated());
    }

    @Test
    void botsFillingTheHiddenFieldAreIgnored() throws Exception {
        mockMvc.perform(post("/api/contact").with(from("10.1.0.5")).contentType(MediaType.APPLICATION_JSON)
                        .content(MESSAGE.replace("}", ",\"website\":\"http://spam.example\"}")))
                .andExpect(status().isCreated());
        assertThat(repository.countByStatus(ContactMessageStatus.NEW)).isZero();
    }
}
