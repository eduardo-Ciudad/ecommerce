package com.eduardo.ecomerce.infra.messaging;

import com.eduardo.ecomerce.application.port.out.OrderEventPublisher;
import lombok.extern.slf4j.Slf4j;
import org.checkerframework.checker.units.qual.C;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;


import java.util.UUID;
@Slf4j
@Component
public class RabbitOrderEventPublisher implements OrderEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    public RabbitOrderEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public void publishOrderPaid(UUID orderId) {
        try {
            rabbitTemplate.convertAndSend(
                    MessagingTopology.EVENTS_EXCHANGE,
                    MessagingTopology.ORDER_PAID_ROUTING_KEY,
                    new OrderPaidMessage(orderId)
            );
            log.info("Evento order.paid publicado para o pedido {}", orderId);
        } catch (AmqpException e) {
            log.warn("Falha ao publicar order.paid para o pedido {}. A varredura vai reenviar.", orderId, e);
        }
    }
}
