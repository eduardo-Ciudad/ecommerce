package com.eduardo.ecomerce.domain.coupon;

import java.util.UUID;

public interface CouponUsage {

    UUID getCouponId();

    Long getUses();
}
