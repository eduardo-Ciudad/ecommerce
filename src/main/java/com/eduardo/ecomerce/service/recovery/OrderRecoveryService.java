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
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.dto.output.recovery.RecoveryContactOutput;
import com.eduardo.ecomerce.dto.output.recovery.RecoveryTemplateOutput;
import com.eduardo.ecomerce.dto.output.recovery.UnpaidOrderItemOutput;
import com.eduardo.ecomerce.dto.output.recovery.UnpaidOrderOutput;
import com.eduardo.ecomerce.email.EmailService;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Pedidos do site cancelados sem pagamento: lista para o admin, modelos de mensagem e registro de contatos. */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderRecoveryService {

    static final Set<OrderStatus> PURCHASED_STATUSES = Set.of(OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.DELIVERED);
    static final int MAX_DAYS = 90;
    static final long EMAIL_COOLDOWN_DAYS = 3;

    private final OrderRepository orderRepository;
    private final OrderRecoveryContactRepository contactRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final RecoveryMessageBuilder messageBuilder;
    private final Clock clock;

    /** O pedido não pago mais recente de cada cliente na janela, com o número de tentativas e a situação. */
    @Transactional(readOnly = true)
    public List<UnpaidOrderOutput> listUnpaid(int days, RecoverySituation situation) {
        if (days < 1 || days > MAX_DAYS) {
            throw new BusinessException("Informe um período entre 1 e " + MAX_DAYS + " dias");
        }

        LocalDateTime since = LocalDateTime.now(clock).minusDays(days);
        Map<UUID, List<Order>> ordersByCustomer = new LinkedHashMap<>();
        for (Order order : orderRepository.findUnpaidSiteOrdersSince(since)) {
            ordersByCustomer.computeIfAbsent(order.getUser().getId(), id -> new ArrayList<>()).add(order);
        }
        if (ordersByCustomer.isEmpty()) {
            return List.of();
        }

        Map<UUID, LocalDateTime> lastPurchaseByCustomer = orderRepository
                .findLastPurchaseByUserIds(ordersByCustomer.keySet(), PURCHASED_STATUSES).stream()
                .collect(Collectors.toMap(UserLastPurchase::getUserId, UserLastPurchase::getLastPurchaseAt));

        List<UUID> latestOrderIds = ordersByCustomer.values().stream().map(list -> list.get(0).getId()).toList();
        Map<UUID, List<OrderRecoveryContact>> contactsByOrder = contactRepository
                .findByOrderIdInOrderByContactedAtDesc(latestOrderIds).stream()
                .collect(Collectors.groupingBy(contact -> contact.getOrder().getId()));

        List<UnpaidOrderOutput> result = new ArrayList<>();
        for (List<Order> customerOrders : ordersByCustomer.values()) {
            Order latest = customerOrders.get(0);
            List<OrderRecoveryContact> contacts = contactsByOrder.getOrDefault(latest.getId(), List.of());
            RecoverySituation current = situationOf(latest, lastPurchaseByCustomer.get(latest.getUser().getId()), contacts);
            if (situation == null || situation == current) {
                result.add(toOutput(latest, customerOrders.size(), current, contacts));
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public RecoveryTemplateOutput template(UUID orderId) {
        Order order = findRecoverableOrder(orderId);
        return new RecoveryTemplateOutput(
                RecoveryMessageBuilder.whatsappNumber(order.getCustomerPhone()),
                messageBuilder.whatsappText(order),
                order.getUser().getEmail(),
                messageBuilder.emailSubject(),
                messageBuilder.emailBody(order),
                messageBuilder.reorderLink(order.getId())
        );
    }

    @Transactional
    public RecoveryContactOutput registerContact(UUID orderId, RecoveryChannel channel, String note, UUID adminId) {
        Order order = findRecoverableOrder(orderId);
        OrderRecoveryContact contact = saveContact(order, channel, note, adminId);
        log.info("Contato de recuperação registrado — orderId: {}, canal: {}", orderId, channel);
        return toContactOutput(contact);
    }

    @Transactional
    public RecoveryContactOutput sendEmail(UUID orderId, String subject, String body, UUID adminId) {
        Order order = findRecoverableOrder(orderId);

        OffsetDateTime cooldownStart = OffsetDateTime.now(clock).minusDays(EMAIL_COOLDOWN_DAYS);
        if (contactRepository.existsByOrderIdAndChannelAndContactedAtAfter(orderId, RecoveryChannel.EMAIL, cooldownStart)) {
            throw new BusinessException("Já foi enviado um e-mail para este pedido nos últimos " + EMAIL_COOLDOWN_DAYS + " dias");
        }

        try {
            emailService.sendPlainText(order.getUser().getEmail(), subject.trim(), body.trim());
        } catch (MailException e) {
            log.error("Falha ao enviar e-mail de recuperação — orderId: {}", orderId, e);
            throw new BusinessException("Não foi possível enviar o e-mail. Tente novamente em instantes");
        }

        OrderRecoveryContact contact = saveContact(order, RecoveryChannel.EMAIL, subject.trim(), adminId);
        log.info("E-mail de recuperação enviado — orderId: {}", orderId);
        return toContactOutput(contact);
    }

    static RecoverySituation situationOf(Order order, LocalDateTime lastPurchaseAt, List<OrderRecoveryContact> contacts) {
        if (lastPurchaseAt != null && lastPurchaseAt.isAfter(order.getCreatedAt())) {
            return RecoverySituation.RECOVERED;
        }
        return contacts.isEmpty() ? RecoverySituation.PENDING_CONTACT : RecoverySituation.CONTACTED;
    }

    private Order findRecoverableOrder(UUID orderId) {
        Order order = orderRepository.findWithItemsById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado"));
        if (order.getStatus() != OrderStatus.CANCELLED || order.getPaidAt() != null || order.getChannel() != OrderChannel.SITE) {
            throw new BusinessException("Este pedido não é um pedido não pago do site");
        }
        return order;
    }

    private OrderRecoveryContact saveContact(Order order, RecoveryChannel channel, String note, UUID adminId) {
        OrderRecoveryContact contact = new OrderRecoveryContact();
        contact.setOrder(order);
        contact.setChannel(channel);
        contact.setNote(note == null || note.isBlank() ? null : note.trim());
        contact.setContactedBy(adminId == null ? null : userRepository.getReferenceById(adminId));
        contact.setContactedAt(OffsetDateTime.now(clock));
        return contactRepository.save(contact);
    }

    private UnpaidOrderOutput toOutput(Order order, int attempts, RecoverySituation situation,
                                       List<OrderRecoveryContact> contacts) {
        List<UnpaidOrderItemOutput> items = order.getItems().stream().map(this::toItemOutput).toList();
        return new UnpaidOrderOutput(
                order.getId(),
                order.getCreatedAt().atZone(ZoneId.systemDefault()).toOffsetDateTime(),
                order.getUser().getId(),
                order.getUser().getName(),
                order.getUser().getEmail(),
                order.getCustomerPhone(),
                RecoveryMessageBuilder.whatsappNumber(order.getCustomerPhone()),
                order.getTotal(),
                order.getPaymentProvider(),
                order.getPaymentMethod(),
                items,
                attempts,
                situation,
                contacts.size(),
                contacts.isEmpty() ? null : toContactOutput(contacts.get(0))
        );
    }

    private UnpaidOrderItemOutput toItemOutput(OrderItem item) {
        String imageUrl = item.getVariant() != null && item.getVariant().getProduct() != null
                ? item.getVariant().getProduct().getImageUrl()
                : null;
        return new UnpaidOrderItemOutput(
                item.getProductName(),
                item.getSize(),
                item.getColor(),
                item.getQuantity(),
                item.getUnitPrice(),
                imageUrl
        );
    }

    private RecoveryContactOutput toContactOutput(OrderRecoveryContact contact) {
        return new RecoveryContactOutput(contact.getId(), contact.getChannel(), contact.getNote(), contact.getContactedAt());
    }
}
