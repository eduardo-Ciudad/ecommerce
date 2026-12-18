package com.eduardo.ecomerce.infra.messaging;

import java.util.UUID;

public record OrderPaidMessage(UUID orderId) {
}
