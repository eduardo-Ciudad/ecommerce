package com.eduardo.ecomerce.application.port.out;

import java.util.UUID;

public interface OrderEventPublisher {

    void publishOrderPaid(UUID orderId);
}