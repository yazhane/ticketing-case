package com.ticketing.api.controller;

import com.ticketing.api.dto.ReservationCreateRequest;
import com.ticketing.api.dto.ReservationResponse;
import com.ticketing.api.exception.ApiException;
import com.ticketing.api.security.UserPrincipal;
import com.ticketing.api.service.IdempotencyService;
import com.ticketing.api.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.UUID;

@RestController
public class ReservationController {

    private final ReservationService reservationService;
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    public ReservationController(ReservationService reservationService, IdempotencyService idempotencyService, ObjectMapper objectMapper) {
        this.reservationService = reservationService;
        this.idempotencyService = idempotencyService;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/api/events/{id}/reservations")
    public ResponseEntity<ReservationResponse> create(@PathVariable("id") UUID eventId,
                                                        @Valid @RequestBody ReservationCreateRequest request,
                                                        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                                        Authentication auth) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw ApiException.badRequest("Idempotency-Key header is required");
        }

        // Scope the key by event id too, so the same key value reused against a different
        // event isn't mistaken for a retry of the same logical request.
        String endpointKey = "reservations:" + eventId;
        String requestBody = objectMapper.writeValueAsString(request);

        Optional<IdempotencyService.CachedResponse> cached = idempotencyService.begin(idempotencyKey, endpointKey, requestBody);
        if (cached.isPresent()) {
            return ResponseEntity.status(cached.get().status())
                    .body(objectMapper.readValue(cached.get().body(), ReservationResponse.class));
        }

        try {
            ReservationResponse response = reservationService.create(eventId, request, (UserPrincipal) auth.getPrincipal());
            idempotencyService.complete(idempotencyKey, endpointKey, HttpStatus.CREATED.value(), objectMapper.writeValueAsString(response));
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (RuntimeException ex) {
            idempotencyService.release(idempotencyKey, endpointKey);
            throw ex;
        }
    }

    @PostMapping("/api/reservations/{id}/confirm")
    public ResponseEntity<ReservationResponse> confirm(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(reservationService.confirm(id, (UserPrincipal) auth.getPrincipal(), auth));
    }

    @PostMapping("/api/reservations/{id}/cancel")
    public ResponseEntity<ReservationResponse> cancel(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(reservationService.cancel(id, (UserPrincipal) auth.getPrincipal(), auth));
    }
}
