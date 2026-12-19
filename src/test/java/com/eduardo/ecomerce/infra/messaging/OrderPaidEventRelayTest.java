package com.eduardo.ecomerce.infra.messaging;

import com.eduardo.ecomerce.application.port.out.OrderEventPublisher;
import com.eduardo.ecomerce.domain.order.OrderPaidEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class OrderPaidEventRelayTest {

    @Mock
    private OrderEventPublisher orderEventPublisher;

    @InjectMocks
    private OrderPaidEventRelay relay;

    @Test
    void onOrderPaid_publicaOrderPaidComOIdDoEvento() {
        UUID orderId = UUID.randomUUID();

        relay.onOrderPaid(new OrderPaidEvent(orderId));

        verify(orderEventPublisher).publishOrderPaid(orderId);
    }

    @Test
    void onOrderPaid_excecaoInesperada_engoleELoga(CapturedOutput output) {
        UUID orderId = UUID.randomUUID();
        doThrow(new IllegalStateException("boom")).when(orderEventPublisher).publishOrderPaid(orderId);

        assertThatCode(() -> relay.onOrderPaid(new OrderPaidEvent(orderId))).doesNotThrowAnyException();
        assertThat(output).contains("Erro inesperado ao repassar order.paid").contains(orderId.toString());
    }

    @Test
    void onOrderPaid_asyncEAfterCommit() throws Exception {
        Method method = OrderPaidEventRelay.class.getMethod("onOrderPaid", OrderPaidEvent.class);

        assertThat(method.isAnnotationPresent(Async.class)).isTrue();
        TransactionalEventListener annotation = method.getAnnotation(TransactionalEventListener.class);
        assertThat(annotation).isNotNull();
        assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(annotation.fallbackExecution()).isFalse();
    }
}
