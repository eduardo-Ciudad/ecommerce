package com.eduardo.ecomerce.infra.security;

import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRole;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String SECRET = "segredo-de-teste-com-mais-de-32-bytes-para-hmac";

    private JwtService jwtService;
    private User user;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secret", SECRET);
        ReflectionTestUtils.setField(jwtService, "expiration", 900_000L);
        ReflectionTestUtils.setField(jwtService, "refreshExpiration", 604_800_000L);

        user = new User();
        user.setId(UUID.randomUUID());
        user.setName("Cliente");
        user.setEmail("cliente@gmail.com");
        user.setRole(UserRole.CLIENT);
        user.setEmailVerified(true);
    }

    @Test
    @DisplayName("Access e refresh emitidos na versão atual são válidos")
    void tokensWithCurrentVersion_areValid() {
        assertThat(jwtService.isTokenValid(jwtService.generateToken(user), user)).isTrue();
        assertThat(jwtService.isTokenValid(jwtService.generateRefreshToken(user), user)).isTrue();
    }

    @Test
    @DisplayName("Depois de revokeSessions, access e refresh antigos deixam de valer")
    void revokeSessions_invalidatesOldTokens() {
        String access = jwtService.generateToken(user);
        String refresh = jwtService.generateRefreshToken(user);

        user.revokeSessions();

        assertThat(jwtService.isTokenValid(access, user)).isFalse();
        assertThat(jwtService.isTokenValid(refresh, user)).isFalse();
        assertThat(jwtService.isTokenValid(jwtService.generateToken(user), user)).isTrue();
    }

    @Test
    @DisplayName("Token emitido antes do deploy (sem a claim ver) continua válido para a versão 0")
    void legacyTokenWithoutVersion_isValidForVersionZero() {
        String legacy = Jwts.builder()
                .subject(user.getEmail())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(jwtService.isTokenValid(legacy, user)).isTrue();

        user.revokeSessions();
        assertThat(jwtService.isTokenValid(legacy, user)).isFalse();
    }
}
