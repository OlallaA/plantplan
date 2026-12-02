package com.olalla.plantplan.security;

import com.olalla.plantplan.config.JwtProperties;
import com.olalla.plantplan.entity.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

@Service
public class JwtService {

    private final JwtProperties properties;
    private final SecretKey key;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
        this.key = signingKey(properties.secret());
    }

    private static SecretKey signingKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("Set PLANTPLAN_JWT_SECRET to a Base64-encoded signing key");
        }

        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException ignored) {
            throw new IllegalStateException("PLANTPLAN_JWT_SECRET must be valid Base64");
        }

        if (decoded.length < 32) {
            throw new IllegalStateException("PLANTPLAN_JWT_SECRET must contain at least 32 bytes before Base64 encoding");
        }
        return Keys.hmacShaKeyFor(decoded);
    }

    public String generateToken(Long userId, Role role) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(properties.expiration());

        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("role", role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
    }

    public boolean isValid(String token) {
        try {
            parseClaims(token);
            return true;
        } catch (Exception exception) {
            return false;
        }
    }

    public Long extractUserId(String token) {
        return Long.valueOf(parseClaims(token).getSubject());
    }

    public Role extractRole(String token) {
        return Role.valueOf(parseClaims(token).get("role", String.class));
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
