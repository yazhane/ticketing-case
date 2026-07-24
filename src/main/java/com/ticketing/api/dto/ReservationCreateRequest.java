package com.ticketing.api.dto;

import jakarta.validation.constraints.Min;

public record ReservationCreateRequest(@Min(1) int seats) {}
