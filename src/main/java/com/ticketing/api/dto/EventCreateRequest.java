package com.ticketing.api.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public record EventCreateRequest(
        @NotBlank String title,
        @NotBlank String venue,
        @NotNull @Future Instant startsAt,
        @NotNull @Future Instant endsAt,
        @Min(1) int capacity
) {}
