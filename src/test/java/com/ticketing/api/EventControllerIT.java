package com.ticketing.api;

import com.ticketing.api.domain.Role;
import com.ticketing.api.domain.User;
import com.ticketing.api.dto.EventCreateRequest;
import com.ticketing.api.dto.EventUpdateRequest;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class EventControllerIT extends IntegrationTestBase {

    @Test
    void organizer_canCreateAndPublishOwnEvent() throws Exception {
        User organizer = createUser("org1@test.dev", Role.ORGANIZER);
        var create = new EventCreateRequest("Conf 2026", "Istanbul Congress Center",
                Instant.now().plus(10, ChronoUnit.DAYS), Instant.now().plus(11, ChronoUnit.DAYS), 100);

        String body = mockMvc.perform(post("/api/events").header("Authorization", bearer(organizer))
                        .contentType("application/json").content(objectMapper.writeValueAsString(create)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.published").value(false))
                .andReturn().getResponse().getContentAsString();
        String eventId = objectMapper.readTree(body).get("id").asText();

        mockMvc.perform(post("/api/events/" + eventId + "/publish").header("Authorization", bearer(organizer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.published").value(true));
    }

    @Test
    void organizer_cannotUpdateAnotherOrganizersEvent() throws Exception {
        User owner = createUser("owner@test.dev", Role.ORGANIZER);
        User intruder = createUser("intruder@test.dev", Role.ORGANIZER);

        var create = new EventCreateRequest("Owned Event", "Venue", Instant.now().plus(5, ChronoUnit.DAYS), Instant.now().plus(6, ChronoUnit.DAYS), 50);
        String body = mockMvc.perform(post("/api/events").header("Authorization", bearer(owner))
                        .contentType("application/json").content(objectMapper.writeValueAsString(create)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String eventId = objectMapper.readTree(body).get("id").asText();

        var update = new EventUpdateRequest("Hijacked", "Venue", Instant.now().plus(5, ChronoUnit.DAYS), Instant.now().plus(6, ChronoUnit.DAYS), 999);
        mockMvc.perform(put("/api/events/" + eventId).header("Authorization", bearer(intruder))
                        .contentType("application/json").content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isForbidden());
    }

    @Test
    void createEvent_withEndBeforeStart_isRejected() throws Exception {
        User organizer = createUser("org2@test.dev", Role.ORGANIZER);
        var invalid = new EventCreateRequest("Bad Event", "Venue", Instant.now().plus(10, ChronoUnit.DAYS), Instant.now().plus(1, ChronoUnit.DAYS), 10);
        mockMvc.perform(post("/api/events").header("Authorization", bearer(organizer))
                        .contentType("application/json").content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void publicDiscovery_onlyReturnsPublishedEvents() throws Exception {
        User organizer = createUser("org3@test.dev", Role.ORGANIZER);
        var draft = new EventCreateRequest("Draft Only", "Venue", Instant.now().plus(5, ChronoUnit.DAYS), Instant.now().plus(6, ChronoUnit.DAYS), 10);
        mockMvc.perform(post("/api/events").header("Authorization", bearer(organizer))
                .contentType("application/json").content(objectMapper.writeValueAsString(draft))).andExpect(status().isCreated());

        mockMvc.perform(get("/api/events/public"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.hasEntry("title", "Draft Only")))));
    }
}
