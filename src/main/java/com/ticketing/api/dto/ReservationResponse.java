package com.ticketing.api.dto;

import com.ticketing.api.domain.ReservationStatus;

import java.time.Instant;
import java.util.UUID;

public record ReservationResponse(UUID id, UUID eventId, UUID userId, ReservationStatus status, int seats, Instant createdAt) {}
