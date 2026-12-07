package com.eduardo.ecomerce.dto.output.recovery;

import com.eduardo.ecomerce.domain.order.PaymentProvider;
import com.eduardo.ecomerce.domain.recovery.RecoverySituation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record UnpaidOrderOutput(
        UUID orderId,
        OffsetDateTime createdAt,
        UUID customerId,
        String customerName,
        String customerEmail,
        String customerPhone,
        String whatsappNumber,
        BigDecimal total,
        PaymentProvider paymentProvider,
        String paymentMethod,
        List<UnpaidOrderItemOutput> items,
        int attempts,
        RecoverySituation situation,
        int contactsCount,
        RecoveryContactOutput lastContact
) {
}
