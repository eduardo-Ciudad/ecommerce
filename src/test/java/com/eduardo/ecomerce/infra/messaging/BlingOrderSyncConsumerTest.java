package com.eduardo.ecomerce.infra.messaging;

import com.eduardo.ecomerce.service.bling.BlingOrderSyncService;
import com.eduardo.ecomerce.service.bling.BlingSyncOutcome;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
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
    void onMessage_primeiraFalha_agendaNaFilaDe30Segundos() {
        when(syncService.sync(orderId)).thenReturn(BlingSyncOutcome.FAILED);

        consumer.onMessage(message(validBody(), null));

        assertRetryScheduled(BlingRetryLevel.THIRTY_SECONDS, 1);
    }

    @ParameterizedTest
    @CsvSource({
            "1, TWO_MINUTES, 2",
            "2, TEN_MINUTES, 3",
            "3, THIRTY_MINUTES, 4"
    })
    void onMessage_falhasSeguintes_agendaNoProximoNivel(int attempt, BlingRetryLevel level, int nextAttempt) {
        when(syncService.sync(orderId)).thenReturn(BlingSyncOutcome.FAILED);

        consumer.onMessage(messageWithAttempt(attempt));

        assertRetryScheduled(level, nextAttempt);
    }

    @Test
    void onMessage_falhaSemEsperasRestantes_confirmaSemPublicar() {
        when(syncService.sync(orderId)).thenReturn(BlingSyncOutcome.FAILED);

        assertThatCode(() -> consumer.onMessage(messageWithAttempt(4))).doesNotThrowAnyException();

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void onMessage_falhaAoAgendarRetry_propagaParaOBrokerRejeitar() {
        when(syncService.sync(orderId)).thenReturn(BlingSyncOutcome.FAILED);
        doThrow(new AmqpException("broker fora")).when(rabbitTemplate).convertAndSend(
                anyString(), anyString(), any(Object.class), any(MessagePostProcessor.class));

        assertThatThrownBy(() -> consumer.onMessage(message(validBody(), null)))
                .isInstanceOf(AmqpException.class);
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

    private void assertRetryScheduled(BlingRetryLevel level, int expectedAttempt) {
        ArgumentCaptor<MessagePostProcessor> captor = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate).convertAndSend(
                eq(MessagingTopology.RETRY_EXCHANGE),
                eq(level.routingKey()),
                eq(new OrderPaidMessage(orderId)),
                captor.capture());

        Message published = captor.getValue().postProcessMessage(message(validBody(), null));
        Object attempt = published.getMessageProperties()
                .getHeaders().get(MessagingTopology.BLING_RETRY_ATTEMPT_HEADER);
        assertThat(attempt).isEqualTo(expectedAttempt);
    }

    private Message messageWithAttempt(int attempt) {
        Message message = message(validBody(), null);
        message.getMessageProperties().setHeader(MessagingTopology.BLING_RETRY_ATTEMPT_HEADER, attempt);
        return message;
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