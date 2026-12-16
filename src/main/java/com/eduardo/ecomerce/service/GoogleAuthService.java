package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.domain.user.UserRole;
import com.eduardo.ecomerce.dto.output.auth.AuthOutput;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.google.GoogleIdentity;
import com.eduardo.ecomerce.infra.google.GoogleTokenVerifier;
import com.eduardo.ecomerce.infra.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * Login com Google a partir do ID token do botão do Google. Três caminhos:
 * conta já vinculada (pelo sub) só entra; e-mail já cadastrado é vinculado e entra; e-mail novo cria a conta.
 * Conta criada pelo Google recebe uma senha aleatória que ninguém conhece (usa o "Esqueci minha senha" se quiser senha).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleAuthService {

    static final String INVALID_CREDENTIALS = "Credenciais inválidas";
    private static final int RANDOM_PASSWORD_BYTES = 32;

    private final GoogleTokenVerifier googleTokenVerifier;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional
    public AuthOutput authenticate(String credential) {
        if (credential == null || credential.isBlank()) {
            throw new BusinessException(INVALID_CREDENTIALS);
        }
        GoogleIdentity identity = googleTokenVerifier.verify(credential);
        if (!identity.emailVerified()) {
            throw new BusinessException(INVALID_CREDENTIALS);
        }

        User user = userRepository.findByGoogleSub(identity.sub())
                .orElseGet(() -> userRepository.findByEmail(identity.email())
                        .map(existing -> linkExistingAccount(existing, identity))
                        .orElseGet(() -> createAccount(identity)));

        return new AuthOutput(jwtService.generateToken(user), jwtService.generateRefreshToken(user));
    }

    private User linkExistingAccount(User existing, GoogleIdentity identity) {
        if (existing.getGoogleSub() != null) {
            throw new BusinessException(INVALID_CREDENTIALS);
        }
        existing.setGoogleSub(identity.sub());

        if (!Boolean.TRUE.equals(existing.getEmailVerified())) {
            existing.setPassword(randomPasswordHash());
            existing.setEmailVerified(true);
            existing.revokeSessions();
        }
        log.info("Conta vinculada ao Google: {}", existing.getEmail());
        return userRepository.save(existing);
    }

    private User createAccount(GoogleIdentity identity) {
        User user = new User();
        user.setName(identity.nameForAccount());
        user.setEmail(identity.email());
        user.setPassword(randomPasswordHash());
        user.setRole(UserRole.CLIENT);
        user.setEmailVerified(true);
        user.setGoogleSub(identity.sub());
        log.info("Nova conta criada pelo Google: {}", identity.email());
        return userRepository.save(user);
    }

    private String randomPasswordHash() {
        byte[] bytes = new byte[RANDOM_PASSWORD_BYTES];
        secureRandom.nextBytes(bytes);
        return passwordEncoder.encode(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }
}
