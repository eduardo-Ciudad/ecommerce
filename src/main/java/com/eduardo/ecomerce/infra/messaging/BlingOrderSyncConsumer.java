package com.eduardo.ecomerce.infra.messaging;

import com.eduardo.ecomerce.service.bling.BlingOrderSyncService;
import com.eduardo.ecomerce.service.bling.BlingSyncOutcome;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import org.springframework.amqp.core.Message;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class BlingOrderSyncConsumer {

    private final BlingOrderSyncService syncService;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final int maxDeliveries;

    public BlingOrderSyncConsumer(BlingOrderSyncService syncService,
                                  RabbitTemplate rabbitTemplate,
                                  ObjectMapper objectMapper,
                                  @Value("${app.messaging.bling-order-sync.max-deliveries}") int maxDeliveries) {
        this.syncService = syncService;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.maxDeliveries = maxDeliveries;
    }

    @RabbitListener(queues = MessagingTopology.BLING_ORDER_SYNC_QUEUE)
    public void onMessage(Message message) {
        long rejections = countRejections(message);
        if (rejections >= maxDeliveries) {
            log.error("Mensagem da {} rejeitada {} vezes, enviando para a DLQ",
                    MessagingTopology.BLING_ORDER_SYNC_QUEUE, rejections);
            sendToDeadLetter(message);
            return;
        }

        OrderPaidMessage payload = readPayload(message);
        if (payload == null) {
            sendToDeadLetter(message);
            return;
        }

        BlingSyncOutcome outcome = syncService.sync(payload.orderId());
        if (outcome == BlingSyncOutcome.FAILED) {
            scheduleRetry(payload, readAttempt(message));
            return;
        }
        log.info("Pedido {} processado pela fila do Bling: {}", payload.orderId(), outcome);
    }

    private void scheduleRetry(OrderPaidMessage payload, int attempt) {
        BlingRetryLevel.forAttempt(attempt).ifPresentOrElse(
                level -> publishRetry(payload, level, attempt + 1),
                () -> log.error("Pedido {} esgotou as esperas do retry do Bling, reenvio só pelo admin",
                        payload.orderId()));
    }

    private void publishRetry(OrderPaidMessage payload, BlingRetryLevel level, int nextAttempt) {
        rabbitTemplate.convertAndSend(
                MessagingTopology.RETRY_EXCHANGE,
                level.routingKey(),
                payload,
                message -> {
                    message.getMessageProperties()
                            .setHeader(MessagingTopology.BLING_RETRY_ATTEMPT_HEADER, nextAttempt);
                    return message;
                });
        log.warn("Pedido {} falhou no Bling, nova tentativa em {}s", payload.orderId(), level.ttlMs() / 1000);
    }

    private int readAttempt(Message message) {
        Object attempt = message.getMessageProperties()
                .getHeaders().get(MessagingTopology.BLING_RETRY_ATTEMPT_HEADER);
        return attempt instanceof Number number ? number.intValue() : 0;
    }

    private OrderPaidMessage readPayload(Message message) {
        try {
            OrderPaidMessage payload = objectMapper.readValue(message.getBody(), OrderPaidMessage.class);
            if (payload.orderId() == null) {
                log.error("Mensagem sem orderId na {}, enviando para a DLQ", MessagingTopology.BLING_ORDER_SYNC_QUEUE);
                return null;
            }
            return payload;
        } catch (IOException e) {
            log.error("Mensagem ilegível na {}, enviando para a DLQ", MessagingTopology.BLING_ORDER_SYNC_QUEUE, e);
            return null;
        }
    }

    private long countRejections(Message message) {
        List<Map<String, ?>> deaths = message.getMessageProperties().getXDeathHeader();
        if (deaths == null) {
            return 0;
        }
        return deaths.stream()
                .filter(death -> MessagingTopology.BLING_ORDER_SYNC_QUEUE.equals(String.valueOf(death.get("queue"))))
                .filter(death -> "rejected".equals(String.valueOf(death.get("reason"))))
                .map(death -> death.get("count"))
                .filter(Number.class::isInstance)
                .mapToLong(count -> ((Number) count).longValue())
                .sum();
    }

    private void sendToDeadLetter(Message message) {
        rabbitTemplate.send(MessagingTopology.DEAD_LETTER_EXCHANGE, MessagingTopology.BLING_ORDER_SYNC_QUEUE, message);
    }

}
