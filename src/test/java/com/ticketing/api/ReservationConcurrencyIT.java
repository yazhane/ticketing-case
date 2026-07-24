package com.ticketing.api;

import com.ticketing.api.domain.Role;
import com.ticketing.api.domain.User;
import com.ticketing.api.dto.EventCreateRequest;
import com.ticketing.api.dto.ReservationCreateRequest;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fires 100 concurrent single-seat reservation requests at a 50-seat event.
 * Exactly 50 must succeed - proves the pessimistic lock in EventRepository.lockById
 * actually prevents overselling under real concurrency, not just in single-threaded tests.
 */
class ReservationConcurrencyIT extends IntegrationTestBase {

    private static final int CAPACITY = 50;
    private static final int CONCURRENT_REQUESTS = 100;

    @Test
    void concurrentReservations_neverExceedCapacity() throws Exception {
        User organizer = createUser("conc-org@test.dev", Role.ORGANIZER);
        User customer = createUser("conc-cust@test.dev", Role.CUSTOMER);

        var create = new EventCreateRequest("Concurrency Show", "Arena", Instant.now().plus(5, ChronoUnit.DAYS), Instant.now().plus(6, ChronoUnit.DAYS), CAPACITY);
        String body = mockMvc.perform(post("/api/events").header("Authorization", bearer(organizer))
                        .contentType("application/json").content(objectMapper.writeValueAsString(create)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String eventId = objectMapper.readTree(body).get("id").asText();
        mockMvc.perform(post("/api/events/" + eventId + "/publish").header("Authorization", bearer(organizer))).andExpect(status().isOk());

        String authHeader = bearer(customer);
        String requestJson = objectMapper.writeValueAsString(new ReservationCreateRequest(1));

        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();

        List<Callable<Void>> tasks = IntStream.range(0, CONCURRENT_REQUESTS)
                .<Callable<Void>>mapToObj(i -> () -> {
                    startGate.await();
                    int statusCode = mockMvc.perform(post("/api/events/" + eventId + "/reservations")
                                    .header("Authorization", authHeader)
                                    .header("Idempotency-Key", UUID.randomUUID().toString())
                                    .contentType("application/json").content(requestJson))
                            .andReturn().getResponse().getStatus();
                    if (statusCode == 201) success.incrementAndGet();
                    else if (statusCode == 409) conflict.incrementAndGet();
                    return null;
                }).collect(Collectors.toList());

        List<Future<Void>> futures = tasks.stream().map(pool::submit).collect(Collectors.toList());
        startGate.countDown();
        for (Future<Void> f : futures) f.get(30, TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(success.get()).isEqualTo(CAPACITY);
        assertThat(conflict.get()).isEqualTo(CONCURRENT_REQUESTS - CAPACITY);
    }
}
