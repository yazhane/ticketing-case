package com.ticketing.api.dto;

import java.time.Instant;
import java.util.UUID;

public record EventResponse(
        UUID id, UUID ownerId, String title, String venue,
        Instant startsAt, Instant endsAt, int capacity, int availableSeats,
        boolean published
) {}
