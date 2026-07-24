package com.ticketing.api;

import com.ticketing.api.domain.Role;
import com.ticketing.api.domain.User;
import com.ticketing.api.dto.EventCreateRequest;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityRoleAccessIT extends IntegrationTestBase {

    private EventCreateRequest sampleEvent() {
        return new EventCreateRequest("Secured Event", "Venue", Instant.now().plus(5, ChronoUnit.DAYS), Instant.now().plus(6, ChronoUnit.DAYS), 10);
    }

    @Test
    void unauthenticatedRequest_returns401() throws Exception {
        mockMvc.perform(post("/api/events").contentType("application/json").content(objectMapper.writeValueAsString(sampleEvent())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customer_cannotCreateEvent() throws Exception {
        User customer = createUser("cust-sec@test.dev", Role.CUSTOMER);
        mockMvc.perform(post("/api/events").header("Authorization", bearer(customer))
                        .contentType("application/json").content(objectMapper.writeValueAsString(sampleEvent())))
                .andExpect(status().isForbidden());
    }

    @Test
    void organizer_cannotCreateReservation() throws Exception {
        User organizer = createUser("org-sec2@test.dev", Role.ORGANIZER);
        mockMvc.perform(post("/api/events/" + java.util.UUID.randomUUID() + "/reservations")
                        .header("Authorization", bearer(organizer))
                        .header("Idempotency-Key", java.util.UUID.randomUUID().toString())
                        .contentType("application/json").content("{\"seats\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidJwtSignature_isTreatedAsUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/events").header("Authorization", "Bearer not.a.valid.jwt")
                        .contentType("application/json").content(objectMapper.writeValueAsString(sampleEvent())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void nonAdmin_cannotAccessActuatorMetrics() throws Exception {
        User organizer = createUser("org-sec3@test.dev", Role.ORGANIZER);
        mockMvc.perform(get("/actuator/metrics").header("Authorization", bearer(organizer))).andExpect(status().isForbidden());
    }

    @Test
    void publicHealthEndpoint_needsNoAuth() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
