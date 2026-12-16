package com.eduardo.ecomerce.dto.input.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** credential = ID token (JWT) entregue pelo botão do Google. */
public record GoogleLoginInput(@NotBlank @Size(max = 4096) String credential) {

    @Override
    public String toString() {
        return "GoogleLoginInput[credential=***]";
    }
}
