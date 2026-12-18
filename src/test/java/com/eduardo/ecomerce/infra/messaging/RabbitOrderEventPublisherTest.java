package com.eduardo.ecomerce.infra.messaging;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.net.ConnectException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RabbitOrderEventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @InjectMocks
    private RabbitOrderEventPublisher publisher;

    @Test
    void devePublicarOrderPaidNoExchangeDeEventosComOIdDoPedido() {
        UUID orderId = UUID.randomUUID();

        publisher.publishOrderPaid(orderId);

        verify(rabbitTemplate).convertAndSend(
                MessagingTopology.EVENTS_EXCHANGE,
                MessagingTopology.ORDER_PAID_ROUTING_KEY,
                new OrderPaidMessage(orderId)
        );
    }

    @Test
    void naoDevePropagarExcecaoQuandoOBrokerEstiverIndisponivel() {
        doThrow(new AmqpConnectException(new ConnectException("Connection refused")))
                .when(rabbitTemplate)
                .convertAndSend(anyString(), anyString(), any(Object.class));

        assertThatCode(() -> publisher.publishOrderPaid(UUID.randomUUID()))
                .doesNotThrowAnyException();
    }
}
