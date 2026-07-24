package com.ticketing.api;

import com.ticketing.api.domain.Role;
import com.ticketing.api.domain.User;
import com.ticketing.api.dto.EventCreateRequest;
import com.ticketing.api.dto.ReservationCreateRequest;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReservationControllerIT extends IntegrationTestBase {

    private String createPublishedEvent(User organizer, int capacity) throws Exception {
        var create = new EventCreateRequest("Show", "Arena", Instant.now().plus(5, ChronoUnit.DAYS), Instant.now().plus(6, ChronoUnit.DAYS), capacity);
        String body = mockMvc.perform(post("/api/events").header("Authorization", bearer(organizer))
                        .contentType("application/json").content(objectMapper.writeValueAsString(create)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String eventId = objectMapper.readTree(body).get("id").asText();
        mockMvc.perform(post("/api/events/" + eventId + "/publish").header("Authorization", bearer(organizer))).andExpect(status().isOk());
        return eventId;
    }

    @Test
    void reservation_withoutIdempotencyKey_isRejected() throws Exception {
        User organizer = createUser("org@test.dev", Role.ORGANIZER);
        User customer = createUser("cust@test.dev", Role.CUSTOMER);
        String eventId = createPublishedEvent(organizer, 10);

        mockMvc.perform(post("/api/events/" + eventId + "/reservations").header("Authorization", bearer(customer))
                        .contentType("application/json").content(objectMapper.writeValueAsString(new ReservationCreateRequest(2))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reservation_createConfirmCancel_happyPath() throws Exception {
        User organizer = createUser("org4@test.dev", Role.ORGANIZER);
        User customer = createUser("cust2@test.dev", Role.CUSTOMER);
        String eventId = createPublishedEvent(organizer, 10);

        String body = mockMvc.perform(post("/api/events/" + eventId + "/reservations").header("Authorization", bearer(customer))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/json").content(objectMapper.writeValueAsString(new ReservationCreateRequest(2))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        String reservationId = objectMapper.readTree(body).get("id").asText();

        mockMvc.perform(post("/api/reservations/" + reservationId + "/confirm").header("Authorization", bearer(customer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        mockMvc.perform(post("/api/reservations/" + reservationId + "/cancel").header("Authorization", bearer(customer)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void reservation_repeatedWithSameIdempotencyKey_doesNotDoubleBook() throws Exception {
        User organizer = createUser("org5@test.dev", Role.ORGANIZER);
        User customer = createUser("cust3@test.dev", Role.CUSTOMER);
        String eventId = createPublishedEvent(organizer, 5);
        String key = UUID.randomUUID().toString();
        var req = new ReservationCreateRequest(5);

        String first = mockMvc.perform(post("/api/events/" + eventId + "/reservations").header("Authorization", bearer(customer))
                        .header("Idempotency-Key", key).contentType("application/json").content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String firstId = objectMapper.readTree(first).get("id").asText();

        String second = mockMvc.perform(post("/api/events/" + eventId + "/reservations").header("Authorization", bearer(customer))
                        .header("Idempotency-Key", key).contentType("application/json").content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String secondId = objectMapper.readTree(second).get("id").asText();

        org.assertj.core.api.Assertions.assertThat(secondId).isEqualTo(firstId);

        // A fresh request for the last seat must fail - proves the retry above didn't double-book.
        mockMvc.perform(post("/api/events/" + eventId + "/reservations").header("Authorization", bearer(customer))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/json").content(objectMapper.writeValueAsString(new ReservationCreateRequest(1))))
                .andExpect(status().isConflict());
    }

    @Test
    void reservation_exceedingCapacity_returnsConflict() throws Exception {
        User organizer = createUser("org7@test.dev", Role.ORGANIZER);
        User customer = createUser("cust5@test.dev", Role.CUSTOMER);
        String eventId = createPublishedEvent(organizer, 3);

        mockMvc.perform(post("/api/events/" + eventId + "/reservations").header("Authorization", bearer(customer))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/json").content(objectMapper.writeValueAsString(new ReservationCreateRequest(4))))
                .andExpect(status().isConflict());
    }

    @Test
    void customer_cannotConfirmAnotherCustomersReservation() throws Exception {
        User organizer = createUser("org9@test.dev", Role.ORGANIZER);
        User customerA = createUser("custA@test.dev", Role.CUSTOMER);
        User customerB = createUser("custB@test.dev", Role.CUSTOMER);
        String eventId = createPublishedEvent(organizer, 10);

        String body = mockMvc.perform(post("/api/events/" + eventId + "/reservations").header("Authorization", bearer(customerA))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/json").content(objectMapper.writeValueAsString(new ReservationCreateRequest(2))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String reservationId = objectMapper.readTree(body).get("id").asText();

        mockMvc.perform(post("/api/reservations/" + reservationId + "/confirm").header("Authorization", bearer(customerB)))
                .andExpect(status().isForbidden());
    }
}
