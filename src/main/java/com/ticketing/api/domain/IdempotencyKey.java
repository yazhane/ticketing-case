package com.ticketing.api.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * One row per (key, endpoint) pair. Lets a retried request return the original
 * result instead of re-executing a reservation.
 */
@Entity
@Table(name = "idempotency_keys", uniqueConstraints = @UniqueConstraint(columnNames = {"idem_key", "endpoint"}))
public class IdempotencyKey {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "idem_key", nullable = false)
    private String key;

    @Column(nullable = false)
    private String endpoint;

    @Column(nullable = false)
    private String requestHash;

    @Lob
    private String responseBody;

    private int responseStatus;

    @Column(nullable = false)
    private Instant createdAt;

    protected IdempotencyKey() {
    }

    public IdempotencyKey(String key, String endpoint, String requestHash) {
        this.key = key;
        this.endpoint = endpoint;
        this.requestHash = requestHash;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getKey() { return key; }
    public String getEndpoint() { return endpoint; }
    public String getRequestHash() { return requestHash; }
    public String getResponseBody() { return responseBody; }
    public int getResponseStatus() { return responseStatus; }

    public void setResponse(int status, String body) {
        this.responseStatus = status;
        this.responseBody = body;
    }

    public boolean isComplete() {
        return responseBody != null;
    }
}
