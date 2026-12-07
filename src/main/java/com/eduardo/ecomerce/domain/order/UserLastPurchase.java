package com.eduardo.ecomerce.domain.order;

import java.time.LocalDateTime;
import java.util.UUID;

public interface UserLastPurchase {

    UUID getUserId();

    LocalDateTime getLastPurchaseAt();
}
