package com.eduardo.ecomerce.infra.messaging;

import com.eduardo.ecomerce.application.port.out.OrderEventPublisher;
import com.eduardo.ecomerce.domain.order.OrderPaidEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderPaidEventRelay {

    private final OrderEventPublisher orderEventPublisher;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderPaid(OrderPaidEvent event) {
        try {
            orderEventPublisher.publishOrderPaid(event.orderId());
        } catch (Exception e) {
            log.error("Erro inesperado ao repassar order.paid do pedido {}", event.orderId(), e);
        }
    }
}
