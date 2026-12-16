package com.eduardo.ecomerce.infra.google;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleConfigTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Sem GOOGLE_CLIENT_ID o login com Google fica desligado, mas a API sobe")
    void emptyClientId_returnsDisabledVerifier(String clientId) {
        assertThat(GoogleConfig.create(clientId)).isInstanceOf(GoogleLoginDisabledVerifier.class);
    }

    @Test
    @DisplayName("Client ID válido usa o verificador oficial do Google")
    void validClientId_returnsAdapter() {
        assertThat(GoogleConfig.create(" 123-abc.apps.googleusercontent.com "))
                .isInstanceOf(GoogleIdTokenVerifierAdapter.class);
    }

    @Test
    @DisplayName("Client secret colado no lugar do Client ID impede a API de subir")
    void clientSecret_failsFast() {
        assertThatThrownBy(() -> GoogleConfig.create("GOCSPX-abcdef"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(GoogleConfig.CLIENT_ID_SUFFIX);
    }
}
