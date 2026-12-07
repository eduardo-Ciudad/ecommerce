package com.eduardo.ecomerce.dto.output.coupon;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;

public record CouponOutput(
        UUID id,
        String code,
        BigDecimal discountPercent,
        Boolean active,
        Boolean firstPurchaseOnly,
        UUID userId,
        Integer maxUses,
        Integer maxUsesPerUser,
        OffsetDateTime expiresAt,
        Boolean listed,
        long usesCount,
        LocalDateTime createdAt
) {
}
