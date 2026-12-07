package com.eduardo.ecomerce.dto.input.recovery;

import com.eduardo.ecomerce.domain.recovery.RecoveryChannel;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RecoveryContactInput(
        @NotNull(message = "Canal é obrigatório")
        RecoveryChannel channel,

        @Size(max = 500, message = "Observação deve ter no máximo 500 caracteres")
        String note
) {
}
