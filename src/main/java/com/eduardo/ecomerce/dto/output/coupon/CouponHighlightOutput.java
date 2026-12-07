package com.eduardo.ecomerce.dto.output.coupon;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record CouponHighlightOutput(
        String code,
        BigDecimal discountPercent,
        OffsetDateTime expiresAt
) {
}
