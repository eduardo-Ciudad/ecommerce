package com.eduardo.ecomerce.dto.output.order;

/** Contato do cliente do pedido. Só é preenchido nas rotas de admin. */
public record CustomerContactInfo(
        String email,
        String phone,
        String document
) {
}
