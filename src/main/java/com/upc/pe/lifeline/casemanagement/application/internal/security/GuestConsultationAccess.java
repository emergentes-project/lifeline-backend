package com.upc.pe.lifeline.casemanagement.application.internal.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.NoSuchElementException;
import java.util.UUID;

/** Scoped capability. It is not an account/service JWT and cannot authenticate other routes. */
@Service
public class GuestConsultationAccess {
    private final SecretKey key;
    private final String issuer;
    private final Duration lifetime;

    public GuestConsultationAccess(@Value("${authorization.jwt.secret}") String secret,
                                   @Value("${authorization.jwt.issuer:lifeline}") String issuer,
                                   @Value("${lifeline.consultations.guest-access-lifetime:P30D}") Duration lifetime) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.issuer = issuer;
        if (lifetime.isNegative() || lifetime.isZero()) {
            throw new IllegalArgumentException("Guest access lifetime must be positive");
        }
        this.lifetime = lifetime;
    }

    public String issue(UUID consultationId) {
        Instant now = Instant.now();
        return Jwts.builder().issuer(issuer).subject(consultationId.toString())
                .claim("token_use", "consultation-followup")
                .issuedAt(Date.from(now)).expiration(Date.from(now.plus(lifetime)))
                .signWith(key, Jwts.SIG.HS256).compact();
    }

    public void require(UUID consultationId, String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).requireIssuer(issuer)
                    .requireSubject(consultationId.toString())
                    .require("token_use", "consultation-followup").build()
                    .parseSignedClaims(token).getPayload();
            if (claims.getExpiration() == null || claims.getIssuedAt() == null
                    || !claims.getExpiration().after(claims.getIssuedAt())) {
                throw new IllegalArgumentException("Invalid lifetime");
            }
        } catch (RuntimeException exception) {
            throw new NoSuchElementException("Consultation is not available");
        }
    }
}
