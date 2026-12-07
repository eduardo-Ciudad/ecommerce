package com.eduardo.ecomerce.dto.input.recovery;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RecoveryEmailInput(
        @NotBlank(message = "Assunto é obrigatório")
        @Size(max = 150, message = "Assunto deve ter no máximo 150 caracteres")
        String subject,

        @NotBlank(message = "Mensagem é obrigatória")
        @Size(max = 5000, message = "Mensagem deve ter no máximo 5000 caracteres")
        String body
) {
}
