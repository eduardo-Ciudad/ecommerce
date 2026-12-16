package com.eduardo.ecomerce.infra.google;

public interface GoogleTokenVerifier {

    /**
     * Confere assinatura, emissor, audiência (o Client ID da GabiKids) e validade do ID token.
     *
     * @throws com.eduardo.ecomerce.infra.exception.BusinessException token inválido, vencido ou de outro app
     * @throws com.eduardo.ecomerce.infra.exception.GoogleLoginUnavailableException login desligado ou Google fora do ar
     */
    GoogleIdentity verify(String idToken);
}
