package com.eduardo.ecomerce.dto.output.product;

import com.eduardo.ecomerce.domain.outfit.MatchReason;

/**
 * Peça sugerida no "Comprar junto". suggestedSize vem null quando o tamanho pedido
 * não tem estoque na cor sugerida: o front pede para o cliente escolher.
 */
public record ProductComplementOutput(
        ProductOutput product,
        String suggestedColor,
        String suggestedSize,
        MatchReason reason
) {
}
