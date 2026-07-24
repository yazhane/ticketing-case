package com.ticketing.api;

import com.ticketing.api.domain.Role;
import com.ticketing.api.security.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "ZmFrZS1kZXYtc2VjcmV0LWtleS1kby1ub3QtdXNlLWluLXByb2R1Y3Rpb24tcGxlYXNlLXJlcGxhY2U=";
    private final JwtService jwtService = new JwtService(SECRET, 15, 7);

    @Test
    void accessToken_carriesExpectedClaims() {
        UUID userId = UUID.randomUUID();
        String token = jwtService.generateAccessToken(userId, "user@example.com", EnumSet.of(Role.ORGANIZER));

        Claims claims = jwtService.parse(token);

        assertThat(jwtService.userId(claims)).isEqualTo(userId);
        assertThat(claims.get("email", String.class)).isEqualTo("user@example.com");
        assertThat(jwtService.roles(claims)).containsExactly("ORGANIZER");
        assertThat(jwtService.isRefreshToken(claims)).isFalse();
    }

    @Test
    void refreshToken_isDistinguishableFromAccessToken() {
        String token = jwtService.generateRefreshToken(UUID.randomUUID());
        assertThat(jwtService.isRefreshToken(jwtService.parse(token))).isTrue();
    }

    @Test
    void tamperedToken_failsSignatureCheck() {
        String token = jwtService.generateAccessToken(UUID.randomUUID(), "a@b.com", EnumSet.of(Role.CUSTOMER));
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThatThrownBy(() -> jwtService.parse(tampered)).isInstanceOf(SignatureException.class);
    }
}
