package com.eduardo.ecomerce.infra.messaging;

import com.eduardo.ecomerce.infra.config.RabbitConfig;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.Binding;

import static org.assertj.core.api.Assertions.assertThat;


public class RabbitConfigTest {

    private final RabbitConfig config = new RabbitConfig(30000);

    @Test
    void ilaPrincipalDeveSerDuravelEMandarRejeitadasParaOExchangeDeRetry() {
        Queue queue = config.blingOrderSyncQueue();
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", MessagingTopology.RETRY_EXCHANGE)
                .containsEntry("x-dead-letter-routing-key", MessagingTopology.BLING_ORDER_SYNC_QUEUE);
    }

    @Test
    void filaDeRetryDeveDevolverParaAFilaPrincipalDepoisDoTtl() {
        Queue queue = config.blingOrderSyncRetryQueue();

        assertThat(queue.getArguments())
                .containsEntry("x-message-ttl", 30000)
                .containsEntry("x-dead-letter-exchange", "")
                .containsEntry("x-dead-letter-routing-key", MessagingTopology.BLING_ORDER_SYNC_QUEUE);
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
