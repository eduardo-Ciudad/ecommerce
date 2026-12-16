package com.eduardo.ecomerce.infra.google;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleIdentityTest {

    @Test
    @DisplayName("Normaliza o e-mail para minúsculas e sem espaços")
    void normalizesEmail() {
        GoogleIdentity identity = new GoogleIdentity("sub", "  Cliente@Gmail.COM ", true, "Maria");

        assertThat(identity.email()).isEqualTo("cliente@gmail.com");
    }

    @Test
    @DisplayName("Usa o nome do Google na conta nova")
    void usesGoogleName() {
        GoogleIdentity identity = new GoogleIdentity("sub", "cliente@gmail.com", true, "  Maria Souza ");

        assertThat(identity.nameForAccount()).isEqualTo("Maria Souza");
    }

    @Test
    @DisplayName("Sem nome, usa a parte do e-mail antes do @")
    void fallsBackToEmailLocalPart() {
        GoogleIdentity identity = new GoogleIdentity("sub", "maria.souza@gmail.com", true, " ");

        assertThat(identity.nameForAccount()).isEqualTo("maria.souza");
    }

    @Test
    @DisplayName("Corta o nome no limite de 100 caracteres da tabela users")
    void truncatesNameTo100() {
        GoogleIdentity identity = new GoogleIdentity("sub", "cliente@gmail.com", true, "a".repeat(150));

        assertThat(identity.nameForAccount()).hasSize(GoogleIdentity.MAX_NAME_LENGTH);
    }

    @Test
    @DisplayName("Sub ou e-mail ausentes são recusados")
    void requiresSubAndEmail() {
        assertThatThrownBy(() -> new GoogleIdentity(null, "cliente@gmail.com", true, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GoogleIdentity("sub", " ", true, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("toString não expõe o sub")
    void toStringMasksSub() {
        GoogleIdentity identity = new GoogleIdentity("sub-secreto", "cliente@gmail.com", true, null);

        assertThat(identity.toString()).doesNotContain("sub-secreto");
    }
}
