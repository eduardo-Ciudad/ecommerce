package com.eduardo.ecomerce.infra.google;

import com.eduardo.ecomerce.infra.exception.GoogleLoginUnavailableException;

/** Usado quando GOOGLE_CLIENT_ID está vazio: a API sobe, mas o login com Google responde 503. */
public class GoogleLoginDisabledVerifier implements GoogleTokenVerifier {

    @Override
    public GoogleIdentity verify(String idToken) {
        throw new GoogleLoginUnavailableException("Login com Google desligado: GOOGLE_CLIENT_ID não configurado");
    }
}
