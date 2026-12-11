package com.eduardo.ecomerce.dto.output.order;

import com.eduardo.ecomerce.domain.order.PaymentProvider;

/** Provedor e parcelas do pagamento. Só é preenchido nas rotas de admin. */
public record PaymentDetailsInfo(
        PaymentProvider provider,
        Integer installments
) {
}
