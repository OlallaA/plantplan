package com.olalla.plantplan.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "revoked_sessions", indexes = @Index(name = "idx_revoked_session_expiry", columnList = "expires_at"))
public class RevokedSession {
    @Id
    @Column(length = 64)
    private String fingerprint;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected RevokedSession() {
    }

    public RevokedSession(String fingerprint, Instant expiresAt) {
        this.fingerprint = fingerprint;
        this.expiresAt = expiresAt;
    }
}
