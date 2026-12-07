package com.eduardo.ecomerce.dto.output.coupon;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record AvailableCouponOutput(
        String code,
        BigDecimal discountPercent,
        boolean firstPurchaseOnly,
        boolean personal,
        OffsetDateTime expiresAt
) {
}
