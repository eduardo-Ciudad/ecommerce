package com.eduardo.ecomerce.infra.google;

import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.GoogleLoginUnavailableException;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.security.GeneralSecurityException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleIdTokenVerifierAdapterTest {

    private GoogleIdTokenVerifier verifier;
    private GoogleIdTokenVerifierAdapter adapter;

    @BeforeEach
    void setUp() {
        verifier = mock(GoogleIdTokenVerifier.class);
        adapter = new GoogleIdTokenVerifierAdapter(verifier);
    }

    private GoogleIdToken tokenWith(GoogleIdToken.Payload payload) {
        GoogleIdToken token = mock(GoogleIdToken.class);
        when(token.getPayload()).thenReturn(payload);
        return token;
    }

    @Test
    @DisplayName("Token válido vira GoogleIdentity com sub, e-mail, verificação e nome")
    void validToken_returnsIdentity() throws Exception {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setSubject("sub-1");
        payload.setEmail("Cliente@Gmail.com");
        payload.setEmailVerified(true);
        payload.set("name", "Maria");
        GoogleIdToken token = tokenWith(payload);
        when(verifier.verify("token")).thenReturn(token);

        GoogleIdentity identity = adapter.verify("token");

        assertThat(identity.sub()).isEqualTo("sub-1");
        assertThat(identity.email()).isEqualTo("cliente@gmail.com");
        assertThat(identity.emailVerified()).isTrue();
        assertThat(identity.name()).isEqualTo("Maria");
    }

    @Test
    @DisplayName("email_verified ausente conta como não verificado")
    void missingEmailVerified_isFalse() throws Exception {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setSubject("sub-1");
        payload.setEmail("cliente@gmail.com");
        GoogleIdToken token = tokenWith(payload);
        when(verifier.verify("token")).thenReturn(token);

        assertThat(adapter.verify("token").emailVerified()).isFalse();
    }

    @Test
    @DisplayName("Token recusado pela biblioteca (assinatura, audiência ou validade) vira credencial inválida")
    void rejectedToken_isInvalidCredentials() throws Exception {
        when(verifier.verify("token")).thenReturn(null);

        assertThatThrownBy(() -> adapter.verify("token"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Credenciais inválidas");
    }

    @Test
    @DisplayName("Texto que nem é JWT vira credencial inválida")
    void malformedToken_isInvalidCredentials() throws Exception {
        when(verifier.verify("lixo")).thenThrow(new IllegalArgumentException("not a jwt"));

        assertThatThrownBy(() -> adapter.verify("lixo")).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("Erro de segurança na verificação vira credencial inválida")
    void securityException_isInvalidCredentials() throws Exception {
        when(verifier.verify("token")).thenThrow(new GeneralSecurityException("bad"));

        assertThatThrownBy(() -> adapter.verify("token")).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("Token sem e-mail não identifica o cliente e é recusado")
    void tokenWithoutEmail_isInvalidCredentials() throws Exception {
        GoogleIdToken.Payload payload = new GoogleIdToken.Payload();
        payload.setSubject("sub-1");
        GoogleIdToken token = tokenWith(payload);
        when(verifier.verify("token")).thenReturn(token);

        assertThatThrownBy(() -> adapter.verify("token")).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("Falha ao buscar as chaves do Google vira login indisponível")
    void ioException_isUnavailable() throws Exception {
        when(verifier.verify("token")).thenThrow(new IOException("timeout"));

        assertThatThrownBy(() -> adapter.verify("token")).isInstanceOf(GoogleLoginUnavailableException.class);
    }

    @Test
    @DisplayName("Verificador desligado responde login indisponível")
    void disabledVerifier_isUnavailable() {
        assertThatThrownBy(() -> new GoogleLoginDisabledVerifier().verify("token"))
                .isInstanceOf(GoogleLoginUnavailableException.class);
    }
}
