package com.eduardo.ecomerce.infra.google;

import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.GoogleLoginUnavailableException;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.security.GeneralSecurityException;

/** Valida o ID token com a biblioteca oficial do Google. O token nunca vai para o log. */
@Slf4j
public class GoogleIdTokenVerifierAdapter implements GoogleTokenVerifier {

    static final String INVALID_CREDENTIALS = "Credenciais inválidas";

    private final GoogleIdTokenVerifier verifier;

    public GoogleIdTokenVerifierAdapter(GoogleIdTokenVerifier verifier) {
        this.verifier = verifier;
    }

    @Override
    public GoogleIdentity verify(String idToken) {
        GoogleIdToken token = validate(idToken);
        if (token == null) {
            throw new BusinessException(INVALID_CREDENTIALS);
        }
        GoogleIdToken.Payload payload = token.getPayload();
        try {
            return new GoogleIdentity(
                    payload.getSubject(),
                    payload.getEmail(),
                    Boolean.TRUE.equals(payload.getEmailVerified()),
                    payload.get("name") instanceof String name ? name : null
            );
        } catch (IllegalArgumentException e) {
            throw new BusinessException(INVALID_CREDENTIALS);
        }
    }

    private GoogleIdToken validate(String idToken) {
        try {
            return verifier.verify(idToken);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            return null;
        } catch (IOException e) {
            log.warn("Login com Google: falha ao buscar as chaves públicas do Google ({})", e.getClass().getSimpleName());
            throw new GoogleLoginUnavailableException("Não foi possível validar o login com Google agora", e);
        }
    }
}
