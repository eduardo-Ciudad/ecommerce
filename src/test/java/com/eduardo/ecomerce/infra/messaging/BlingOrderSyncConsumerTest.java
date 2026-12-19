package com.eduardo.ecomerce.infra.messaging;

import com.eduardo.ecomerce.service.bling.BlingOrderSyncService;
import com.eduardo.ecomerce.service.bling.BlingSyncOutcome;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BlingOrderSyncConsumerTest {

    private static final int MAX_DELIVERIES = 10;

    @Mock
    private BlingOrderSyncService syncService;

    @Mock
    private RabbitTemplate rabbitTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final UUID orderId = UUID.randomUUID();
    private BlingOrderSyncConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new BlingOrderSyncConsumer(syncService, rabbitTemplate, objectMapper, MAX_DELIVERIES);
    }

    @ParameterizedTest
    @EnumSource(value = BlingSyncOutcome.class, names = {"SENT", "SKIPPED", "DISABLED"})
    void onMessage_resultadoFinal_confirmaSemErro(BlingSyncOutcome outcome) {
        when(syncService.sync(orderId)).thenReturn(outcome);

        assertThatCode(() -> consumer.onMessage(message(validBody(), null))).doesNotThrowAnyException();

        verify(syncService).sync(orderId);
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void onMessage_failed_rejeitaParaIrAoRetry() {
        when(syncService.sync(orderId)).thenReturn(BlingSyncOutcome.FAILED);

        assertThatThrownBy(() -> consumer.onMessage(message(validBody(), null)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasMessageContaining(orderId.toString());
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void onMessage_rejeicoesAbaixoDoLimite_processaNormalmente() {
        when(syncService.sync(orderId)).thenReturn(BlingSyncOutcome.SENT);
        Message message = message(validBody(), List.of(
                death(MessagingTopology.BLING_ORDER_SYNC_QUEUE, "rejected", MAX_DELIVERIES - 1)));

        consumer.onMessage(message);

        verify(syncService).sync(orderId);
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void onMessage_rejeicoesNoLimite_mandaParaDlqSemChamarOBling() {
        Message message = message(validBody(), List.of(
                death(MessagingTopology.BLING_ORDER_SYNC_QUEUE, "rejected", MAX_DELIVERIES)));

        assertThatCode(() -> consumer.onMessage(message)).doesNotThrowAnyException();

        verify(rabbitTemplate).send(
                eq(MessagingTopology.DEAD_LETTER_EXCHANGE),
                eq(MessagingTopology.BLING_ORDER_SYNC_QUEUE),
                same(message));
        verify(syncService, never()).sync(any());
    }

    @Test
    void onMessage_mortesDeOutraFilaOuPorExpiracao_naoContamNoFusivel() {
        when(syncService.sync(orderId)).thenReturn(BlingSyncOutcome.SENT);
        Message message = message(validBody(), List.of(
                death(MessagingTopology.BLING_ORDER_SYNC_RETRY_QUEUE, "expired", 50),
                death("outra.fila", "rejected", 50)));

        consumer.onMessage(message);

        verify(syncService).sync(orderId);
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void onMessage_jsonInvalido_mandaParaDlq() {
        Message message = message("isso nao e json", null);

        assertThatCode(() -> consumer.onMessage(message)).doesNotThrowAnyException();

        verify(rabbitTemplate).send(
                eq(MessagingTopology.DEAD_LETTER_EXCHANGE),
                eq(MessagingTopology.BLING_ORDER_SYNC_QUEUE),
                same(message));
        verifyNoInteractions(syncService);
    }

    @Test
    void onMessage_semOrderId_mandaParaDlq() {
        Message message = message("{}", null);

        consumer.onMessage(message);

        verify(rabbitTemplate).send(
                eq(MessagingTopology.DEAD_LETTER_EXCHANGE),
                eq(MessagingTopology.BLING_ORDER_SYNC_QUEUE),
                same(message));
        verifyNoInteractions(syncService);
    }

    @Test
    void onMessage_escutaAFilaDoBling() throws Exception {
        Method method = BlingOrderSyncConsumer.class.getMethod("onMessage", Message.class);

        RabbitListener annotation = method.getAnnotation(RabbitListener.class);

        assertThat(annotation).isNotNull();
        assertThat(annotation.queues()).containsExactly(MessagingTopology.BLING_ORDER_SYNC_QUEUE);
    }

    private String validBody() {
        return "{\"orderId\":\"" + orderId + "\"}";
    }

    private Message message(String body, List<Map<String, Object>> xDeath) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        if (xDeath != null) {
            properties.setHeader("x-death", xDeath);
        }
        return new Message(body.getBytes(StandardCharsets.UTF_8), properties);
    }

    private Map<String, Object> death(String queue, String reason, long count) {
        return Map.of("queue", queue, "reason", reason, "count", count);
    }
}