package com.k8s.healthoperator.infrastructure.security;

import com.k8s.healthoperator.domain.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final long accessTokenExpiration;
    private final long refreshTokenExpiration;

    public JwtTokenProvider(
            JwtEncoder encoder,
            JwtDecoder decoder,
            @Value("${jwt.access-token-expiration:900}") long accessTokenExpiration,
            @Value("${jwt.refresh-token-expiration:604800}") long refreshTokenExpiration) {
        this.encoder = encoder;
        this.decoder = decoder;
        this.accessTokenExpiration = accessTokenExpiration;
        this.refreshTokenExpiration = refreshTokenExpiration;
    }

    public String generateAccessToken(User user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("health-operator")
            .subject(user.getId().toString())
            .claim("email", user.getEmail())
            .claim("role", user.getRole())
            .claim("roles", java.util.List.of(user.getRole()))
            .claim("firstName", user.getFirstName() != null ? user.getFirstName() : "")
            .claim("lastName", user.getLastName() != null ? user.getLastName() : "")
            .issuedAt(now)
            .expiresAt(now.plus(accessTokenExpiration, ChronoUnit.SECONDS))
            .id(UUID.randomUUID().toString())
            .build();

        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    public String generateRefreshToken() {
        return UUID.randomUUID().toString() + "-" + UUID.randomUUID().toString();
    }

    public long getRefreshTokenExpiration() {
        return refreshTokenExpiration;
    }

    public Jwt validateToken(String token) {
        return decoder.decode(token);
    }
}
