package com.ticketing.api.dto;

import java.time.Instant;
import java.util.List;

public record ErrorResponse(Instant timestamp, int status, String code, String message, List<String> details) {
    public ErrorResponse(int status, String code, String message) {
        this(Instant.now(), status, code, message, List.of());
    }
}
