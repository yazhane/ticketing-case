package com.ticketing.api.service;

import com.ticketing.api.domain.IdempotencyKey;
import com.ticketing.api.exception.ApiException;
import com.ticketing.api.repository.IdempotencyKeyRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Idempotency-Key handling for reservation creation. One row per (key, endpoint):
 * - new key -> row inserted, caller proceeds
 * - same key + same request body -> cached response returned, no side effects re-run
 * - same key + different body -> 409 (key reuse with a different payload is a client bug)
 * - two concurrent requests with the same brand-new key -> the unique constraint on
 *   (idem_key, endpoint) makes the loser's insert fail, so it gets a clean 409 instead
 *   of double-executing the reservation.
 */
@Service
public class IdempotencyService {

    private final IdempotencyKeyRepository repository;

    public IdempotencyService(IdempotencyKeyRepository repository) {
        this.repository = repository;
    }

    public record CachedResponse(int status, String body) {}

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<CachedResponse> begin(String key, String endpoint, String requestBody) {
        String requestHash = sha256(requestBody);

        Optional<IdempotencyKey> existing = repository.findByKeyAndEndpoint(key, endpoint);
        if (existing.isPresent()) {
            IdempotencyKey record = existing.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw ApiException.conflict("Idempotency-Key already used with a different request payload");
            }
            if (record.isComplete()) {
                return Optional.of(new CachedResponse(record.getResponseStatus(), record.getResponseBody()));
            }
            throw ApiException.conflict("A request with this Idempotency-Key is already in progress");
        }

        try {
            repository.save(new IdempotencyKey(key, endpoint, requestHash));
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("A request with this Idempotency-Key is already in progress");
        }
        return Optional.empty();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(String key, String endpoint, int status, String responseBody) {
        repository.findByKeyAndEndpoint(key, endpoint).ifPresent(record -> {
            record.setResponse(status, responseBody);
            repository.save(record);
        });
    }

    /** Frees the key on failure so the caller can safely retry after fixing a transient error. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void release(String key, String endpoint) {
        repository.findByKeyAndEndpoint(key, endpoint).filter(r -> !r.isComplete()).ifPresent(repository::delete);
    }

    private String sha256(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
