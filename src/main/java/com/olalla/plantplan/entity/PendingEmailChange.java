package com.olalla.plantplan.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.Instant;

@Embeddable
public class PendingEmailChange {
    @Column(name = "pending_email", length = 150)
    private String email;

    @Column(name = "email_change_digest", length = 64, unique = true)
    private String digest;

    @Column(name = "email_change_expires_at")
    private Instant expiresAt;

    protected PendingEmailChange() {}

    public PendingEmailChange(String email, String digest, Instant expiresAt) {
        this.email = email;
        this.digest = digest;
        this.expiresAt = expiresAt;
    }

    public String getEmail() {
        return email;
    }

    public String getDigest() {
        return digest;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
