package com.ticketing.api;

import com.ticketing.api.domain.Role;
import com.ticketing.api.domain.User;
import com.ticketing.api.repository.UserRepository;
import com.ticketing.api.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.EnumSet;
import java.util.Set;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class IntegrationTestBase {

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected UserRepository userRepository;
    @Autowired protected PasswordEncoder passwordEncoder;
    @Autowired protected JwtService jwtService;

    @BeforeEach
    void cleanUsers() {
        userRepository.deleteAll();
    }

    protected User createUser(String email, Role role) {
        return userRepository.save(new User(email, passwordEncoder.encode("Password123!"), EnumSet.of(role)));
    }

    protected String bearer(User user) {
        return "Bearer " + jwtService.generateAccessToken(user.getId(), user.getEmail(), Set.copyOf(user.getRoles()));
    }
}
