package com.eduardo.ecomerce.dto.output.coupon;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record CouponValidationOutput(
        String code,
        BigDecimal discountPercent,
        boolean firstPurchaseOnly,
        OffsetDateTime expiresAt
) {
}
