package com.eduardo.ecomerce.service;


import com.eduardo.ecomerce.domain.order.OrderStatus;
import com.eduardo.ecomerce.dto.output.order.OrderOutput;
import com.eduardo.ecomerce.dto.output.orderitem.OrderItemOutput;
import com.eduardo.ecomerce.email.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @InjectMocks
    private EmailService emailService;

    private OrderOutput order;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(emailService, "sender", "no-reply@gabikids.com");
        ReflectionTestUtils.setField(emailService, "adminEmail", "contato.gabikids@gmail.com");

        OrderItemOutput item = new OrderItemOutput(
                UUID.randomUUID(), UUID.randomUUID(), "Vestido Rosa", "P", null, 2, new BigDecimal("29.90"), null, null, null);

        order = new OrderOutput(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("74.80"),
                OrderStatus.PENDING, null, null,
                "PAC", new BigDecimal("15.00"), 7,
                "Maria Silva", "15046-806", "Rua Teste", "100", null,
                "Centro", "Rio Preto", "SP",
                List.of(item), LocalDateTime.now(),
                null, BigDecimal.ZERO,
                false, null, null,
                com.eduardo.ecomerce.domain.order.OrderChannel.SITE, null, null,
                null, null, null
        );
    }

    @Test
    void shouldSendEmailWithOrderDetails() {
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);

        emailService.sendNewOrderNotification(order, "maria@example.com");

        verify(mailSender).send(captor.capture());
        SimpleMailMessage sent = captor.getValue();

        assertThat(sent.getTo()).containsExactly("contato.gabikids@gmail.com");
        assertThat(sent.getSubject()).isEqualTo("Novo pedido recebido — GabiKids");
        assertThat(sent.getText())
                .contains(order.id().toString())
                .contains("Maria Silva")
                .contains("maria@example.com")
                .contains("Vestido Rosa")
                .contains("74.80")
                .contains("Vestido Rosa (tam. P) x2");
    }



    @Test
    void shouldIncludeColorInEmailWhenVariantHasColor() {
        OrderItemOutput coloredItem = new OrderItemOutput(
                UUID.randomUUID(), UUID.randomUUID(), "Short Moletinho", "4", "Rosa Neon", 1, new BigDecimal("34.99"), null, null, null);
        OrderOutput coloredOrder = new OrderOutput(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("49.99"),
                OrderStatus.PENDING, null, null,
                "PAC", new BigDecimal("15.00"), 7,
                "Maria Silva", "15046-806", "Rua Teste", "100", null,
                "Centro", "Rio Preto", "SP",
                List.of(coloredItem), LocalDateTime.now(),
                null, BigDecimal.ZERO,
                false, null, null,
                com.eduardo.ecomerce.domain.order.OrderChannel.SITE, null, null,
                null, null, null
        );
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);

        emailService.sendNewOrderNotification(coloredOrder, "maria@example.com");

        verify(mailSender).send(captor.capture());
        assertThat(captor.getValue().getText())
                .contains("Short Moletinho (tam. 4, cor Rosa Neon) x1");
    }

    @Test
    void shouldIncludeSkuAndEanInEmailWhenAvailable() {
        OrderItemOutput codedItem = new OrderItemOutput(
                UUID.randomUUID(), UUID.randomUUID(), "Short Moletinho", "4", "Rosa Neon", 1,
                new BigDecimal("34.99"), "SM-ROSA-4", "7891234567895", null);
        OrderOutput codedOrder = new OrderOutput(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("49.99"),
                OrderStatus.PENDING, null, null,
                "PAC", new BigDecimal("15.00"), 7,
                "Maria Silva", "15046-806", "Rua Teste", "100", null,
                "Centro", "Rio Preto", "SP",
                List.of(codedItem), LocalDateTime.now(),
                null, BigDecimal.ZERO,
                false, null, null,
                com.eduardo.ecomerce.domain.order.OrderChannel.SITE, null, null,
                null, null, null
        );
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);

        emailService.sendNewOrderNotification(codedOrder, "maria@example.com");

        verify(mailSender).send(captor.capture());
        assertThat(captor.getValue().getText())
                .contains("Short Moletinho (tam. 4, cor Rosa Neon) x1")
                .contains("SKU: SM-ROSA-4 | EAN: 7891234567895");
    }

    @Test
    void shouldOmitCodesInEmailWhenVariantHasNoSkuOrEan() {
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);

        emailService.sendNewOrderNotification(order, "maria@example.com");

        verify(mailSender).send(captor.capture());
        assertThat(captor.getValue().getText())
                .doesNotContain("SKU:")
                .doesNotContain("EAN:");
    }

    @Test
    void shouldNotThrowWhenMailSenderFails() {
        doThrow(new MailSendException("SMTP indisponível") {})
                .when(mailSender).send(any(SimpleMailMessage.class));

        assertDoesNotThrow(() -> emailService.sendNewOrderNotification(order, "maria@example.com"));
    }

    @Test
    void sendAdminAlert_enviaParaEmailAdministrativo() {
        emailService.sendAdminAlert("Pagamento em pedido expirado", "Pedido d3aae31d, transação trx-1");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage sent = captor.getValue();
        assertThat(sent.getTo()[0]).isEqualTo("contato.gabikids@gmail.com");
        assertThat(sent.getSubject()).isEqualTo("[Alerta] Pagamento em pedido expirado — GabiKids");
        assertThat(sent.getText()).isEqualTo("Pedido d3aae31d, transação trx-1");
    }

    @Test
    void sendAdminAlert_falhaNoEnvio_naoPropagaExcecao() {
        doThrow(new MailSendException("SMTP fora")).when(mailSender).send(any(SimpleMailMessage.class));

        assertDoesNotThrow(() -> emailService.sendAdminAlert("Assunto", "Texto"));
    }

    @Test
    void shouldSendPlainTextFromStoreSender() {
        emailService.sendPlainText("ana@example.com", "Assunto", "Corpo");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage message = captor.getValue();
        assertThat(message.getFrom()).isEqualTo("no-reply@gabikids.com");
        assertThat(message.getTo()[0]).isEqualTo("ana@example.com");
        assertThat(message.getSubject()).isEqualTo("Assunto");
        assertThat(message.getText()).isEqualTo("Corpo");
    }

    @Test
    void shouldPropagateFailureOnPlainTextSoCallerKnows() {
        doThrow(new MailSendException("smtp fora")).when(mailSender).send(any(SimpleMailMessage.class));

        assertThrows(MailSendException.class, () -> emailService.sendPlainText("ana@example.com", "Assunto", "Corpo"));
    }
}
