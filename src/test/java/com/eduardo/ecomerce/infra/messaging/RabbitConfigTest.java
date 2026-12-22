package com.eduardo.ecomerce.infra.messaging;

import com.eduardo.ecomerce.infra.config.RabbitConfig;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.Binding;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.assertj.core.api.Assertions.entry;


public class RabbitConfigTest {

    private final RabbitConfig config = new RabbitConfig();

    @Test
    void ilaPrincipalDeveSerDuravelEMandarRejeitadasParaOExchangeDeRetry() {
        Queue queue = config.blingOrderSyncQueue();
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", MessagingTopology.RETRY_EXCHANGE)
                .containsEntry("x-dead-letter-routing-key", MessagingTopology.BLING_ORDER_SYNC_QUEUE);
    }

    @Test
    void retry_declaraUmaFilaEUmBindingPorNivel() {
        assertThat(retryQueues()).extracting(Queue::getName).containsExactly(
                "bling.order-sync.retry",
                "bling.order-sync.retry.2m",
                "bling.order-sync.retry.10m",
                "bling.order-sync.retry.30m");
        assertThat(retryBindings()).hasSize(BlingRetryLevel.values().length);
    }

    @ParameterizedTest
    @EnumSource(BlingRetryLevel.class)
    void filaDeRetry_esperaOTtlEVoltaParaAFilaPrincipal(BlingRetryLevel level) {
        Queue queue = retryQueues().stream()
                .filter(candidate -> candidate.getName().equals(level.queue()))
                .findFirst()
                .orElseThrow();

        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments()).containsOnly(
                entry("x-message-ttl", level.ttlMs()),
                entry("x-dead-letter-exchange", ""),
                entry("x-dead-letter-routing-key", MessagingTopology.BLING_ORDER_SYNC_QUEUE));
    }

    @ParameterizedTest
    @EnumSource(BlingRetryLevel.class)
    void filaDeRetry_ligadaAoExchangeDeRetryPelaRoutingKeyDoNivel(BlingRetryLevel level) {
        Binding binding = retryBindings().stream()
                .filter(candidate -> candidate.getDestination().equals(level.queue()))
                .findFirst()
                .orElseThrow();

        assertThat(binding.getExchange()).isEqualTo(MessagingTopology.RETRY_EXCHANGE);
        assertThat(binding.getRoutingKey()).isEqualTo(level.routingKey());
    }

    private List<Queue> retryQueues() {
        return config.blingOrderSyncRetryTopology().getDeclarablesByType(Queue.class);
    }

    private List<Binding> retryBindings() {
        return config.blingOrderSyncRetryTopology().getDeclarablesByType(Binding.class);
    }

    @Test
    void filaPrincipalDeveEscutarOrderPaidNoExchangeDeEventos() {
        Binding binding = config.blingOrderSyncBinding();

        assertThat(binding.getDestination()).isEqualTo(MessagingTopology.BLING_ORDER_SYNC_QUEUE);
        assertThat(binding.getExchange()).isEqualTo(MessagingTopology.EVENTS_EXCHANGE);
        assertThat(binding.getRoutingKey()).isEqualTo(MessagingTopology.ORDER_PAID_ROUTING_KEY);
    }

    @Test
    void dlqDeveEstarLigadaAoDeadLetterExchange() {
        Binding binding = config.blingOrderSyncDlqBinding();

        assertThat(binding.getDestination()).isEqualTo(MessagingTopology.BLING_ORDER_SYNC_DLQ);
        assertThat(binding.getExchange()).isEqualTo(MessagingTopology.DEAD_LETTER_EXCHANGE);
    }
}
