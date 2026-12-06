package com.olalla.plantplan.security;

import com.olalla.plantplan.config.JwtProperties;
import com.olalla.plantplan.entity.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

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

    public String generateToken(Long userId, Role role, long credentialVersion) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(properties.expiration());

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(String.valueOf(userId))
                .claim("role", role.name())
                .claim("ver", credentialVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
    }

    public Optional<SessionClaims> readSession(String token) {
        try {
            Claims claims = parseClaims(token);
            Long version = claims.get("ver", Long.class);
            if (claims.getExpiration() == null) return Optional.empty();
            return Optional.of(new SessionClaims(Long.parseLong(claims.getSubject()), version == null ? 0 : version,
                    fingerprint(token), claims.getExpiration().toInstant()));
        } catch (JwtException | IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    public record SessionClaims(long userId, long credentialVersion, String fingerprint, Instant expiresAt) {
    }

    private String fingerprint(String token) {
        // The signed input is stable even if the signature has more than one Base64 representation.
        String signedInput = token.substring(0, token.lastIndexOf('.'));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(signedInput.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required to identify revoked sessions", exception);
        }
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
