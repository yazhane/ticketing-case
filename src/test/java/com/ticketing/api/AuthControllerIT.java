package com.ticketing.api;

import com.ticketing.api.dto.LoginRequest;
import com.ticketing.api.dto.RefreshRequest;
import com.ticketing.api.dto.RegisterRequest;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuthControllerIT extends IntegrationTestBase {

    @Test
    void register_asCustomer_returnsTokens() throws Exception {
        var request = new RegisterRequest("customer1@test.dev", "Password123!", Set.of("CUSTOMER"));
        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty());
    }

    @Test
    void register_asAdmin_isRejected() throws Exception {
        var request = new RegisterRequest("wannabe-admin@test.dev", "Password123!", Set.of("ADMIN"));
        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void register_duplicateEmail_returnsConflict() throws Exception {
        var request = new RegisterRequest("dup@test.dev", "Password123!", Set.of("CUSTOMER"));
        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict());
    }

    @Test
    void login_withWrongPassword_returnsUnauthorized() throws Exception {
        var register = new RegisterRequest("login1@test.dev", "Password123!", Set.of("CUSTOMER"));
        mockMvc.perform(post("/api/auth/register").contentType("application/json").content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated());

        var login = new LoginRequest("login1@test.dev", "WrongPassword!");
        mockMvc.perform(post("/api/auth/login").contentType("application/json").content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refresh_withAccessTokenInsteadOfRefreshToken_isRejected() throws Exception {
        var register = new RegisterRequest("refresh1@test.dev", "Password123!", Set.of("CUSTOMER"));
        String body = mockMvc.perform(post("/api/auth/register").contentType("application/json").content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String accessToken = objectMapper.readTree(body).get("accessToken").asText();

        mockMvc.perform(post("/api/auth/refresh").contentType("application/json")
                        .content(objectMapper.writeValueAsString(new RefreshRequest(accessToken))))
                .andExpect(status().isUnauthorized());
    }
}
