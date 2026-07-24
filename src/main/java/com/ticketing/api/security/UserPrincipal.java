package com.ticketing.api.security;

import java.util.UUID;

public record UserPrincipal(UUID userId, String email) {
}
