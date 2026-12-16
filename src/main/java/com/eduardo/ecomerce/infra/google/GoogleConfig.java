package com.eduardo.ecomerce.infra.google;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class GoogleConfig {

    static final String CLIENT_ID_SUFFIX = ".apps.googleusercontent.com";

    @Bean
    GoogleTokenVerifier googleTokenVerifier(@Value("${google.client-id:}") String clientId) {
        return create(clientId);
    }

    static GoogleTokenVerifier create(String clientId) {
        String id = clientId == null ? "" : clientId.strip();
        if (id.isEmpty()) {
            return new GoogleLoginDisabledVerifier();
        }
        if (!id.endsWith(CLIENT_ID_SUFFIX)) {
            throw new IllegalStateException(
                    "Configuração inválida, a API não vai subir: GOOGLE_CLIENT_ID deve terminar em "
                            + CLIENT_ID_SUFFIX + " (é o Client ID, não o client secret)"
            );
        }
        GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
                .setAudience(List.of(id))
                .build();
        return new GoogleIdTokenVerifierAdapter(verifier);
    }
}
