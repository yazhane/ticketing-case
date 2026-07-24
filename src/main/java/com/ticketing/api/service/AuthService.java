package com.ticketing.api.service;

import com.ticketing.api.domain.Role;
import com.ticketing.api.domain.User;
import com.ticketing.api.dto.AuthResponse;
import com.ticketing.api.dto.LoginRequest;
import com.ticketing.api.dto.RegisterRequest;
import com.ticketing.api.exception.ApiException;
import com.ticketing.api.repository.UserRepository;
import com.ticketing.api.security.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                        AuthenticationManager authenticationManager, JwtService jwtService, AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw ApiException.conflict("Email already registered");
        }

        Set<Role> roles = parseRoles(request.roles());
        // Self-registration is deliberately limited to CUSTOMER: ADMIN/ORGANIZER accounts
        // must be provisioned by an existing admin, so this endpoint can't be used to
        // grant yourself elevated access.
        if (!roles.equals(EnumSet.of(Role.CUSTOMER))) {
            throw ApiException.badRequest("Self-registration is only permitted for the CUSTOMER role");
        }

        User user = new User(request.email(), passwordEncoder.encode(request.password()), roles);
        userRepository.save(user);
        auditService.record(user.getId(), "USER_REGISTERED", "User", user.getId().toString());

        return issueTokens(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(request.email(), request.password()));

        User user = userRepository.findByEmail(request.email())
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));
        user.setLastLoginAt(Instant.now());
        userRepository.save(user);
        auditService.record(user.getId(), "USER_LOGIN", "User", user.getId().toString());

        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse refresh(String refreshToken) {
        Claims claims;
        try {
            claims = jwtService.parse(refreshToken);
        } catch (JwtException | IllegalArgumentException e) {
            throw ApiException.unauthorized("Invalid or expired refresh token");
        }
        if (!jwtService.isRefreshToken(claims)) {
            throw ApiException.unauthorized("Token is not a refresh token");
        }

        UUID userId = jwtService.userId(claims);
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
        return issueTokens(user);
    }

    private AuthResponse issueTokens(User user) {
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRoles());
        String refreshToken = jwtService.generateRefreshToken(user.getId());
        return new AuthResponse(accessToken, refreshToken, jwtService.accessTokenTtlSeconds());
    }

    private Set<Role> parseRoles(Set<String> raw) {
        try {
            return raw.stream().map(String::toUpperCase).map(Role::valueOf).collect(Collectors.toSet());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Invalid role. Allowed: ADMIN, ORGANIZER, CUSTOMER");
        }
    }
}
