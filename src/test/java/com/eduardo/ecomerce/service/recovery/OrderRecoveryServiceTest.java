package com.eduardo.ecomerce.service.recovery;

import com.eduardo.ecomerce.domain.order.Order;
import com.eduardo.ecomerce.domain.order.OrderChannel;
import com.eduardo.ecomerce.domain.order.OrderRepository;
import com.eduardo.ecomerce.domain.order.OrderStatus;
import com.eduardo.ecomerce.domain.order.UserLastPurchase;
import com.eduardo.ecomerce.domain.orderitem.OrderItem;
import com.eduardo.ecomerce.domain.recovery.OrderRecoveryContact;
import com.eduardo.ecomerce.domain.recovery.OrderRecoveryContactRepository;
import com.eduardo.ecomerce.domain.recovery.RecoveryChannel;
import com.eduardo.ecomerce.domain.recovery.RecoverySituation;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.dto.output.recovery.RecoveryContactOutput;
import com.eduardo.ecomerce.dto.output.recovery.RecoveryTemplateOutput;
import com.eduardo.ecomerce.dto.output.recovery.UnpaidOrderOutput;
import com.eduardo.ecomerce.email.EmailService;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderRecoveryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T15:00:00Z");
    private static final LocalDateTime NOW_LOCAL = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderRecoveryContactRepository contactRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailService emailService;

    private OrderRecoveryService service;

    @BeforeEach
    void setUp() {
        RecoveryMessageBuilder builder = new RecoveryMessageBuilder("https://www.gabikidstore.com");
        service = new OrderRecoveryService(orderRepository, contactRepository, userRepository, emailService, builder,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static User customer(String name) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setName(name);
        user.setEmail(name.toLowerCase().replace(" ", ".") + "@example.com");
        return user;
    }

    private static Order unpaid(User user, LocalDateTime createdAt) {
        Order order = new Order();
        order.setId(UUID.randomUUID());
        order.setUser(user);
        order.setStatus(OrderStatus.CANCELLED);
        order.setChannel(OrderChannel.SITE);
        order.setTotal(new BigDecimal("205.30"));
        order.setCustomerPhone("17996247172");
        order.setPaymentMethod("pix");
        order.setCreatedAt(createdAt);
        OrderItem item = new OrderItem();
        item.setProductName("Conjunto Verão");
        item.setSize("4");
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("89.90"));
        order.getItems().add(item);
        return order;
    }

    private static UserLastPurchase lastPurchase(UUID userId, LocalDateTime at) {
        return new UserLastPurchase() {
            public UUID getUserId() { return userId; }
            public LocalDateTime getLastPurchaseAt() { return at; }
        };
    }

    private static OrderRecoveryContact contact(Order order, RecoveryChannel channel, OffsetDateTime at) {
        OrderRecoveryContact contact = new OrderRecoveryContact();
        contact.setId(UUID.randomUUID());
        contact.setOrder(order);
        contact.setChannel(channel);
        contact.setContactedAt(at);
        return contact;
    }


    // ---------- Lista ----------

    @Test
    void shouldShowOnlyLatestUnpaidOrderPerCustomerWithAttempts() {
        User ana = customer("Ana Souza");
        Order latest = unpaid(ana, NOW_LOCAL.minusHours(2));
        Order older = unpaid(ana, NOW_LOCAL.minusHours(3));
        when(orderRepository.findUnpaidSiteOrdersSince(NOW_LOCAL.minusDays(30))).thenReturn(List.of(latest, older));
        when(orderRepository.findLastPurchaseByUserIds(any(), eq(OrderRecoveryService.PURCHASED_STATUSES)))
                .thenReturn(List.of());
        when(contactRepository.findByOrderIdInOrderByContactedAtDesc(List.of(latest.getId()))).thenReturn(List.of());

        List<UnpaidOrderOutput> result = service.listUnpaid(30, null);

        assertThat(result).singleElement().satisfies(output -> {
            assertThat(output.orderId()).isEqualTo(latest.getId());
            assertThat(output.attempts()).isEqualTo(2);
            assertThat(output.situation()).isEqualTo(RecoverySituation.PENDING_CONTACT);
            assertThat(output.whatsappNumber()).isEqualTo("5517996247172");
            assertThat(output.customerEmail()).isEqualTo("ana.souza@example.com");
            assertThat(output.items()).singleElement().satisfies(item -> assertThat(item.productName()).isEqualTo("Conjunto Verão"));
            assertThat(output.lastContact()).isNull();
        });
    }

    @Test
    void shouldMarkRecoveredWhenCustomerPaidAnotherOrderAfterwards() {
        User ana = customer("Ana Souza");
        Order order = unpaid(ana, NOW_LOCAL.minusDays(2));
        when(orderRepository.findUnpaidSiteOrdersSince(any())).thenReturn(List.of(order));
        when(orderRepository.findLastPurchaseByUserIds(any(), any()))
                .thenReturn(List.of(lastPurchase(ana.getId(), NOW_LOCAL.minusDays(1))));
        when(contactRepository.findByOrderIdInOrderByContactedAtDesc(any()))
                .thenReturn(List.of(contact(order, RecoveryChannel.WHATSAPP, OffsetDateTime.now(Clock.fixed(NOW, ZoneOffset.UTC)))));

        assertThat(service.listUnpaid(30, null))
                .singleElement()
                .satisfies(output -> assertThat(output.situation()).isEqualTo(RecoverySituation.RECOVERED));
    }

    @Test
    void shouldNotTreatPurchaseBeforeTheUnpaidOrderAsRecovery() {
        User ana = customer("Ana Souza");
        Order order = unpaid(ana, NOW_LOCAL.minusDays(2));
        when(orderRepository.findUnpaidSiteOrdersSince(any())).thenReturn(List.of(order));
        when(orderRepository.findLastPurchaseByUserIds(any(), any()))
                .thenReturn(List.of(lastPurchase(ana.getId(), NOW_LOCAL.minusDays(40))));
        when(contactRepository.findByOrderIdInOrderByContactedAtDesc(any())).thenReturn(List.of());

        assertThat(service.listUnpaid(30, null))
                .singleElement()
                .satisfies(output -> assertThat(output.situation()).isEqualTo(RecoverySituation.PENDING_CONTACT));
    }

    @Test
    void shouldMarkContactedAndExposeLastContact() {
        User ana = customer("Ana Souza");
        Order order = unpaid(ana, NOW_LOCAL.minusDays(1));
        OffsetDateTime recent = OffsetDateTime.parse("2026-12-07T10:00:00Z");
        OffsetDateTime older = OffsetDateTime.parse("2026-12-06T10:00:00Z");
        when(orderRepository.findUnpaidSiteOrdersSince(any())).thenReturn(List.of(order));
        when(orderRepository.findLastPurchaseByUserIds(any(), any())).thenReturn(List.of());
        when(contactRepository.findByOrderIdInOrderByContactedAtDesc(any())).thenReturn(List.of(
                contact(order, RecoveryChannel.EMAIL, recent),
                contact(order, RecoveryChannel.WHATSAPP, older)));

        assertThat(service.listUnpaid(30, null)).singleElement().satisfies(output -> {
            assertThat(output.situation()).isEqualTo(RecoverySituation.CONTACTED);
            assertThat(output.contactsCount()).isEqualTo(2);
            assertThat(output.lastContact().channel()).isEqualTo(RecoveryChannel.EMAIL);
            assertThat(output.lastContact().contactedAt()).isEqualTo(recent);
        });
    }

    @Test
    void shouldFilterBySituation() {
        User ana = customer("Ana Souza");
        User bia = customer("Bia Lima");
        Order anaOrder = unpaid(ana, NOW_LOCAL.minusHours(1));
        Order biaOrder = unpaid(bia, NOW_LOCAL.minusHours(2));
        when(orderRepository.findUnpaidSiteOrdersSince(any())).thenReturn(List.of(anaOrder, biaOrder));
        when(orderRepository.findLastPurchaseByUserIds(any(), any())).thenReturn(List.of());
        when(contactRepository.findByOrderIdInOrderByContactedAtDesc(any()))
                .thenReturn(List.of(contact(biaOrder, RecoveryChannel.WHATSAPP, OffsetDateTime.parse("2026-12-07T10:00:00Z"))));

        assertThat(service.listUnpaid(30, RecoverySituation.PENDING_CONTACT))
                .extracting(UnpaidOrderOutput::orderId)
                .containsExactly(anaOrder.getId());
    }

    @Test
    void shouldReturnEmptyListWithoutExtraQueries() {
        when(orderRepository.findUnpaidSiteOrdersSince(any())).thenReturn(List.of());

        assertThat(service.listUnpaid(30, null)).isEmpty();
        verify(orderRepository, never()).findLastPurchaseByUserIds(any(), any());
        verify(contactRepository, never()).findByOrderIdInOrderByContactedAtDesc(any());
    }

    @Test
    void shouldRejectInvalidWindow() {
        assertThrows(BusinessException.class, () -> service.listUnpaid(0, null));
        assertThrows(BusinessException.class, () -> service.listUnpaid(91, null));
    }


    // ---------- Modelos e contatos ----------

    @Test
    void shouldBuildTemplatesForUnpaidOrder() {
        Order order = unpaid(customer("Ana Souza"), NOW_LOCAL.minusHours(2));
        when(orderRepository.findWithItemsById(order.getId())).thenReturn(Optional.of(order));

        RecoveryTemplateOutput template = service.template(order.getId());

        assertThat(template.whatsappNumber()).isEqualTo("5517996247172");
        assertThat(template.whatsappText()).startsWith("Oi, Ana!");
        assertThat(template.emailTo()).isEqualTo("ana.souza@example.com");
        assertThat(template.reorderLink()).endsWith("/refazer-pedido.html?order=" + order.getId());
    }

    @Test
    void shouldRejectPaidOrLocalOrders() {
        Order paid = unpaid(customer("Ana Souza"), NOW_LOCAL);
        paid.setStatus(OrderStatus.PAID);
        Order local = unpaid(customer("Bia Lima"), NOW_LOCAL);
        local.setChannel(OrderChannel.LOCAL);
        when(orderRepository.findWithItemsById(paid.getId())).thenReturn(Optional.of(paid));
        when(orderRepository.findWithItemsById(local.getId())).thenReturn(Optional.of(local));

        assertThrows(BusinessException.class, () -> service.template(paid.getId()));
        assertThrows(BusinessException.class, () -> service.template(local.getId()));
    }

    @Test
    void shouldThrowNotFoundForMissingOrder() {
        UUID id = UUID.randomUUID();
        when(orderRepository.findWithItemsById(id)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.template(id));
    }

    @Test
    void shouldRegisterWhatsappContactWithAdminAndTime() {
        Order order = unpaid(customer("Ana Souza"), NOW_LOCAL.minusHours(2));
        UUID adminId = UUID.randomUUID();
        User admin = new User();
        admin.setId(adminId);
        when(orderRepository.findWithItemsById(order.getId())).thenReturn(Optional.of(order));
        when(userRepository.getReferenceById(adminId)).thenReturn(admin);
        when(contactRepository.save(any(OrderRecoveryContact.class))).thenAnswer(inv -> inv.getArgument(0));

        RecoveryContactOutput output = service.registerContact(order.getId(), RecoveryChannel.WHATSAPP, "  ", adminId);

        ArgumentCaptor<OrderRecoveryContact> captor = ArgumentCaptor.forClass(OrderRecoveryContact.class);
        verify(contactRepository).save(captor.capture());
        assertThat(captor.getValue().getContactedBy()).isSameAs(admin);
        assertThat(captor.getValue().getNote()).isNull();
        assertThat(output.channel()).isEqualTo(RecoveryChannel.WHATSAPP);
        assertThat(output.contactedAt()).isEqualTo(OffsetDateTime.parse("2026-12-07T15:00:00Z"));
    }


    // ---------- E-mail ----------

    @Test
    void shouldSendEmailToCustomerAndRegisterContact() {
        Order order = unpaid(customer("Ana Souza"), NOW_LOCAL.minusHours(2));
        when(orderRepository.findWithItemsById(order.getId())).thenReturn(Optional.of(order));
        when(contactRepository.existsByOrderIdAndChannelAndContactedAtAfter(
                order.getId(), RecoveryChannel.EMAIL, OffsetDateTime.parse("2026-12-04T15:00:00Z"))).thenReturn(false);
        when(contactRepository.save(any(OrderRecoveryContact.class))).thenAnswer(inv -> inv.getArgument(0));

        RecoveryContactOutput output = service.sendEmail(order.getId(), " Assunto ", " Corpo ", null);

        verify(emailService).sendPlainText("ana.souza@example.com", "Assunto", "Corpo");
        assertThat(output.channel()).isEqualTo(RecoveryChannel.EMAIL);
    }

    @Test
    void shouldBlockEmailWithinCooldown() {
        Order order = unpaid(customer("Ana Souza"), NOW_LOCAL.minusHours(2));
        when(orderRepository.findWithItemsById(order.getId())).thenReturn(Optional.of(order));
        when(contactRepository.existsByOrderIdAndChannelAndContactedAtAfter(any(), eq(RecoveryChannel.EMAIL), any()))
                .thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.sendEmail(order.getId(), "Assunto", "Corpo", null));

        assertThat(ex.getMessage()).contains("3 dias");
        verify(emailService, never()).sendPlainText(anyString(), anyString(), anyString());
        verify(contactRepository, never()).save(any());
    }

    @Test
    void shouldNotRegisterContactWhenEmailFails() {
        Order order = unpaid(customer("Ana Souza"), NOW_LOCAL.minusHours(2));
        when(orderRepository.findWithItemsById(order.getId())).thenReturn(Optional.of(order));
        when(contactRepository.existsByOrderIdAndChannelAndContactedAtAfter(any(), any(), any())).thenReturn(false);
        doThrow(new MailSendException("smtp fora")).when(emailService).sendPlainText(anyString(), anyString(), anyString());

        assertThrows(BusinessException.class, () -> service.sendEmail(order.getId(), "Assunto", "Corpo", null));
        verify(contactRepository, never()).save(any());
    }
}
