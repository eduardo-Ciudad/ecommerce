package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.address.Address;
import com.eduardo.ecomerce.domain.address.AddressRepository;
import com.eduardo.ecomerce.domain.cart.Cart;
import com.eduardo.ecomerce.domain.cart.CartRepository;
import com.eduardo.ecomerce.domain.cartitem.CartItem;
import com.eduardo.ecomerce.domain.cartitem.CartItemRepository;
import com.eduardo.ecomerce.domain.coupon.Coupon;
import com.eduardo.ecomerce.domain.order.Order;
import com.eduardo.ecomerce.domain.order.OrderChannel;
import com.eduardo.ecomerce.domain.order.OrderPaidEvent;
import com.eduardo.ecomerce.domain.order.OrderRepository;
import com.eduardo.ecomerce.domain.order.OrderStatus;
import com.eduardo.ecomerce.domain.order.PaymentProvider;
import com.eduardo.ecomerce.domain.orderitem.OrderItem;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.dto.input.order.CreateLocalSaleInput;
import com.eduardo.ecomerce.dto.input.order.CreateOrderInput;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.order.BlingSyncInfo;
import com.eduardo.ecomerce.dto.output.order.CustomerContactInfo;
import com.eduardo.ecomerce.dto.output.order.PaymentDetailsInfo;
import com.eduardo.ecomerce.dto.output.order.OrderOutput;
import com.eduardo.ecomerce.dto.output.orderitem.OrderItemOutput;
import com.eduardo.ecomerce.dto.output.shipping.ShippingOutput;
import com.eduardo.ecomerce.email.EmailService;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import com.eduardo.ecomerce.infra.shipping.FreeShippingPolicy;
import com.eduardo.ecomerce.infra.validation.DocumentNumbers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final String LOOSE_ITEM_SKU = "DIVERSOS";

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final UserRepository userRepository;
    private final ProductVariantRepository productVariantRepository;
    private final AddressRepository addressRepository;
    private final ShippingService shippingService;
    private final TransactionTemplate transactionTemplate;
    private final EmailService emailService;
    private final CouponService couponService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private final FreeShippingPolicy freeShippingPolicy;

    public record ExpiringOrderSnapshot(UUID orderId, String paymentId, BigDecimal total, PaymentProvider provider) {}

    /** Tempo extra após o prazo antes de expirar pedido InfinitePay: dá margem para o webhook de um pagamento de última hora. */
    public static final long INFINITEPAY_CONFIRMATION_GRACE_MINUTES = 10;

    @Transactional
    public OrderOutput create(UUID userId, CreateOrderInput input) {
        Cart cart = cartRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Carrinho não encontrado"));

        List<CartItem> cartItems = cartItemRepository.findByCartId(cart.getId());

        if (cartItems.isEmpty()) {
            throw new BusinessException("Carrinho está vazio");
        }

        for (CartItem cartItem : cartItems) {
            if (cartItem.getVariant().getStock() < cartItem.getQuantity()) {
                throw new BusinessException("Estoque insuficiente para a variante: " + cartItem.getVariant().getId());
            }
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));

        if (!Boolean.TRUE.equals(user.getEmailVerified())) {
            throw new BusinessException("Verifique seu email antes de finalizar a compra");
        }

        Address address = addressRepository.findByIdAndUserId(input.addressId(), userId)
                .orElseThrow(() -> new ResourceNotFoundException("Endereço não encontrado"));

        ShippingOutput shipping = shippingService.calculateByMethod(address.getCep(), input.shippingMethod());

        Coupon coupon = null;
        if (input.couponCode() != null && !input.couponCode().isBlank()) {
            coupon = couponService.resolveForOrder(input.couponCode(), userId);
        }

        Order order = new Order();
        order.setUser(user);
        order.setStatus(OrderStatus.PENDING);

        order.setShippingMethod(shipping.method());
        order.setShippingDeadlineDays(shipping.deadlineDays());

        order.setRecipientName(user.getName());
        order.setRecipientCep(address.getCep());
        order.setRecipientStreet(address.getStreet());
        order.setRecipientNumber(address.getNumber());
        order.setRecipientComplement(address.getComplement());
        order.setRecipientNeighborhood(address.getNeighborhood());
        order.setRecipientCity(address.getCity());
        order.setRecipientState(address.getState());

        BigDecimal subtotal = BigDecimal.ZERO;

        for (CartItem cartItem : cartItems) {
            ProductVariant variant = cartItem.getVariant();

            order.getItems().add(buildItem(order, variant, cartItem.getQuantity(), variant.getPrice()));

            subtotal = subtotal.add(variant.getPrice().multiply(BigDecimal.valueOf(cartItem.getQuantity())));

            variant.setStock(variant.getStock() - cartItem.getQuantity());
            productVariantRepository.save(variant);
        }

        BigDecimal discount = BigDecimal.ZERO;
        if (coupon != null) {
            discount = couponService.calculateDiscount(subtotal, coupon.getDiscountPercent());
            order.setCoupon(coupon);
            order.setCouponCode(coupon.getCode());
            order.setDiscountAmount(discount);
        }

        BigDecimal productsTotal = subtotal.subtract(discount);
        ShippingOutput chargedShipping = freeShippingPolicy.apply(shipping, productsTotal);
        order.setShippingPrice(chargedShipping.price());

        BigDecimal total = productsTotal.add(chargedShipping.price());

        order.setTotal(total);

        orderRepository.save(order);
        log.info("Pedido criado — usuário: {}, orderId: {}, cupom: {}, desconto: {}, frete grátis: {}",
                userId, order.getId(), order.getCouponCode(), order.getDiscountAmount(),
                chargedShipping.freeShipping());
        cartItemRepository.deleteByCartId(cart.getId());

        OrderOutput output = toOutput(order);
        emailService.sendNewOrderNotification(output, user.getEmail());
        return output;
    }

    /**
     * Venda de balcão registrada pelo admin. Baixa o estoque na hora, já sai DELIVERED e entra na
     * fila do Bling pelo mesmo OrderPaidEvent do site (listener AFTER_COMMIT).
     */
    @Transactional
    public OrderOutput createLocalSale(UUID adminId, CreateLocalSaleInput input) {
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));

        Map<UUID, Integer> quantities = new LinkedHashMap<>();
        Map<UUID, BigDecimal> manualPrices = new HashMap<>();
        List<CreateLocalSaleInput.Item> looseItems = new ArrayList<>();
        for (CreateLocalSaleInput.Item item : input.items()) {
            if (item.isAvulso()) {
                looseItems.add(item);
                continue;
            }
            if (quantities.containsKey(item.variantId())
                    && !samePrice(manualPrices.get(item.variantId()), item.unitPrice())) {
                throw new BusinessException("Mesma variante com preços diferentes: " + item.variantId());
            }
            quantities.merge(item.variantId(), item.quantity(), Integer::sum);
            if (item.unitPrice() != null) {
                manualPrices.put(item.variantId(), item.unitPrice());
            }
        }

        Order order = new Order();
        order.setUser(admin);
        order.setChannel(OrderChannel.LOCAL);
        order.setStatus(OrderStatus.PENDING);
        order.setPaymentMethod(input.paymentMethod().code());
        order.setCustomerName(blankToNull(input.customerName()));
        order.setCustomerPhone(DocumentNumbers.onlyDigits(blankToNull(input.customerPhone())));
        order.setCustomerDocument(DocumentNumbers.onlyDigits(blankToNull(input.customerDocument())));
        order.setBlingContactId(input.blingContactId());

        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map.Entry<UUID, Integer> entry : quantities.entrySet()) {
            ProductVariant variant = productVariantRepository.findById(entry.getKey())
                    .orElseThrow(() -> new ResourceNotFoundException("Variante não encontrada: " + entry.getKey()));
            int quantity = entry.getValue();
            if (variant.getStock() < quantity) {
                throw new BusinessException("Estoque insuficiente para a variante: " + variant.getId());
            }

            BigDecimal unitPrice = manualPrices.getOrDefault(variant.getId(), variant.getPrice());
            order.getItems().add(buildItem(order, variant, quantity, unitPrice));
            subtotal = subtotal.add(unitPrice.multiply(BigDecimal.valueOf(quantity)));

            variant.setStock(variant.getStock() - quantity);
            productVariantRepository.save(variant);
        }

        for (CreateLocalSaleInput.Item loose : looseItems) {
            order.getItems().add(buildLooseItem(order, loose));
            subtotal = subtotal.add(loose.unitPrice().multiply(BigDecimal.valueOf(loose.quantity())));
        }

        BigDecimal discount = input.discountAmount() != null ? input.discountAmount() : BigDecimal.ZERO;
        if (discount.compareTo(subtotal) >= 0) {
            throw new BusinessException("Desconto deve ser menor que o total dos itens");
        }
        order.setDiscountAmount(discount);
        order.setTotal(subtotal.subtract(discount));

        order.completeLocalSale(LocalDateTime.now(clock));
        orderRepository.save(order);
        eventPublisher.publishEvent(new OrderPaidEvent(order.getId()));

        log.info("Venda local registrada — admin: {}, orderId: {}, pagamento: {}, total: {}, preços manuais: {}",
                adminId, order.getId(), order.getPaymentMethod(), order.getTotal(), manualPrices);
        return toOutput(order);
    }

    private static boolean samePrice(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.compareTo(b) == 0;
    }

    private static OrderItem buildItem(Order order, ProductVariant variant, int quantity, BigDecimal unitPrice) {
        OrderItem orderItem = new OrderItem();
        orderItem.setOrder(order);
        orderItem.setVariant(variant);
        orderItem.setQuantity(quantity);
        orderItem.setUnitPrice(unitPrice);
        orderItem.setListUnitPrice(variant.getPrice());
        orderItem.setProductName(variant.getProduct().getName());
        orderItem.setSize(variant.getSize());
        orderItem.setColor(variant.getColor());
        orderItem.setSku(variant.getSku());
        orderItem.setGtin(variant.getGtin());
        return orderItem;
    }

    /** Item avulso do balcão (acessório sem cadastro): sem variante nem estoque, vai ao Bling sem produto.id. */
    private static OrderItem buildLooseItem(Order order, CreateLocalSaleInput.Item item) {
        OrderItem orderItem = new OrderItem();
        orderItem.setOrder(order);
        orderItem.setQuantity(item.quantity());
        orderItem.setUnitPrice(item.unitPrice());
        orderItem.setListUnitPrice(item.unitPrice());
        orderItem.setProductName(item.description().trim());
        orderItem.setSku(LOOSE_ITEM_SKU);
        return orderItem;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public PageResponse<OrderOutput> findByUserId(UUID userId, Pageable pageable) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("Usuário não encontrado");
        }
        return PageResponse.from(orderRepository.findByUserId(userId, pageable).map(this::toOutput));
    }

    public PageResponse<OrderOutput> findAll(Pageable pageable) {
        return PageResponse.from(orderRepository.findAll(pageable).map(this::toAdminOutput));
    }

    @Transactional(readOnly = true)
    public OrderOutput findByIdForAdmin(UUID id) {
        return orderRepository.findById(id)
                .map(this::toAdminOutput)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado"));
    }

    @Transactional(readOnly = true)
    public OrderOutput findByUserIdAndOrderId(UUID userId, UUID orderId) {
        Order order = orderRepository.findByIdAndUserId(orderId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado"));
        return toOutput(order);
    }

    @Transactional
    public OrderOutput updateStatus(UUID id, OrderStatus status) {
        Order order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado"));

        OrderStatus current = order.getStatus();
        if (current == status) {
            throw new BusinessException("O pedido já esta com o status" + current + "para" + status);
        }
        if (!current.canTransition(status)) {
            throw new BusinessException( "Transição inválida: não é possível mudar de " + current + " para " + status);
        }

        order.setStatus(status);
        orderRepository.save(order);

        if (status == OrderStatus.CANCELLED) {
            restoreStock(order);
        }

        log.info("Status do pedido atualizado — orderId: {}, status: {}", id, status);
        return toOutput(order);
    }

    public Optional<ExpiringOrderSnapshot> lockPendingOrderForExpiration(UUID orderId) {
        return transactionTemplate.execute(status -> {
            Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);

            if (order == null || order.getStatus() != OrderStatus.PENDING) {
                return Optional.empty();
            }

            String activePaymentId = order.hasActivePaymentAttempt() ? order.getPaymentId() : null;
            return Optional.of(new ExpiringOrderSnapshot(
                    order.getId(), activePaymentId, order.getTotal(), order.getPaymentProvider()));
        });
    }

    /**
     * Expira pedido pago pela InfinitePay que não recebeu confirmação. Não há o que cancelar lá
     * (o link expira sozinho pelo valid_until); só cancela o pedido e devolve o estoque após a carência.
     */
    public boolean expireInfinitePayOrder(UUID orderId) {
        return Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);

            if (order == null
                    || order.getStatus() != OrderStatus.PENDING
                    || order.getPaymentProvider() != PaymentProvider.INFINITEPAY) {
                log.warn("Pedido {} não é mais um pedido InfinitePay pendente — expiração ignorada", orderId);
                return false;
            }

            LocalDateTime graceEnd = order.getPaymentDeadline().plusMinutes(INFINITEPAY_CONFIRMATION_GRACE_MINUTES);
            if (LocalDateTime.now(clock).isBefore(graceEnd)) {
                log.info("Pedido {} InfinitePay ainda na carência de confirmação — expira a partir de {}",
                        orderId, graceEnd);
                return false;
            }

            order.setStatus(OrderStatus.CANCELLED);
            order.setPaymentStatus("cancelled");
            orderRepository.save(order);
            restoreStock(order);
            log.info("Pedido {} InfinitePay expirado sem pagamento confirmado — cancelado e estoque devolvido", orderId);
            return true;
        }));
    }

    public boolean cancelExpiredOrderWithoutPayment(UUID orderId) {
        return Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);

            boolean stillEligible = order != null
                    && order.getStatus() == OrderStatus.PENDING
                    && !order.hasActivePaymentAttempt();

            if (!stillEligible) {
                log.warn("Pedido {} mudou de estado durante a expiração (verificação de pagamento órfão) — nenhuma alteração aplicada. Requer investigação se inesperado.",
                        orderId);
                return false;
            }

            order.setStatus(OrderStatus.CANCELLED);
            orderRepository.save(order);
            restoreStock(order);
            log.info("Pedido {} expirado sem pagamento (confirmado com o Mercado Pago) — cancelado e estoque devolvido",
                    orderId);
            return true;
        }));
    }

    public boolean finalizeExpiredOrderCancellation(UUID orderId, String expectedPaymentId) {
        return Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);

            boolean paymentIdMatches = order != null
                    && (order.getPaymentId() == null || expectedPaymentId.equals(order.getPaymentId()));

            boolean stillMatches = paymentIdMatches && order.getStatus() == OrderStatus.PENDING;

            if (!stillMatches) {
                log.warn("Pedido {} mudou de estado durante a expiração — payment {} foi cancelado no Mercado " +
                        "Pago, mas o pedido não foi alterado localmente. Requer investigação.", orderId, expectedPaymentId);
                return false;
            }

            order.setPaymentId(expectedPaymentId);
            order.setStatus(OrderStatus.CANCELLED);
            orderRepository.save(order);
            restoreStock(order);
            log.info("Pedido {} cancelado por expiração — payment {} confirmado cancelado no Mercado Pago",
                    orderId, expectedPaymentId);
            return true;
        }));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void restoreStock(Order order) {
        for (OrderItem item : order.getItems()) {
            ProductVariant variant = item.getVariant();
            if (variant == null) {
                continue;
            }
            variant.setStock(variant.getStock() + item.getQuantity());
            productVariantRepository.save(variant);
        }
        log.info("Estoque devolvido — orderId: {}", order.getId());
    }

    @Transactional
    public OrderOutput cancelByCustomer(UUID userId, UUID orderId) {
        Order order = orderRepository.findByIdAndUserIdForUpdate(orderId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido nao encontrado"));

        if (order.getStatus() != OrderStatus.PENDING) {
            throw  new BusinessException("esse pedido nao pode ser alterado");
        }
        if (order.hasActivePaymentAttempt()) {
            throw new BusinessException(
                    "Esse pedido já tem um pagamento em andamento e não pode ser cancelado automaticamente. Entre em contato com o suporte.");
        }

        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);
        restoreStock(order);

        log.info("Pedido cancelado pelo cliente — orderId: {}, userId: {}", orderId, userId);
        return toOutput(order);
    }



    private OrderOutput toAdminOutput(Order order) {
        BlingSyncInfo bling = new BlingSyncInfo(
                order.getBlingSyncStatus(),
                order.getBlingOrderId(),
                order.getBlingSyncAttempts(),
                order.getBlingSyncError(),
                order.getBlingSyncedAt()
        );
        return toOutput(order, bling, toCustomerContact(order), toPaymentDetails(order));
    }

    /** Na venda no balcão o user do pedido é o próprio admin: o e-mail dele não é do cliente. */
    private CustomerContactInfo toCustomerContact(Order order) {
        String email = order.getChannel() == OrderChannel.LOCAL || order.getUser() == null
                ? null
                : order.getUser().getEmail();
        return new CustomerContactInfo(email, order.getCustomerPhone(), order.getCustomerDocument());
    }

    /** Provedor só existe depois que o pagamento começou; o default da entidade (MERCADO_PAGO) não conta. */
    private PaymentDetailsInfo toPaymentDetails(Order order) {
        PaymentProvider provider = order.getChannel() == OrderChannel.LOCAL || order.getPaymentStatus() == null
                ? null
                : order.getPaymentProvider();
        return new PaymentDetailsInfo(provider, order.getPaymentInstallments());
    }

    private OrderOutput toOutput(Order order) {
        return toOutput(order, null, null, null);
    }

    private OrderOutput toOutput(Order order, BlingSyncInfo bling,
                                 CustomerContactInfo customer, PaymentDetailsInfo payment) {
        List<OrderItemOutput> items = order.getItems().stream()
                .map(this::toItemOutput)
                .toList();
        return new OrderOutput(
                order.getId(),
                order.getUser().getId(),
                order.getTotal(),
                order.getStatus(),
                order.getPaymentStatus(),
                order.getCheckoutUrl(),
                order.getShippingMethod(),
                order.getShippingPrice(),
                order.getShippingDeadlineDays(),
                order.getRecipientName(),
                order.getRecipientCep(),
                order.getRecipientStreet(),
                order.getRecipientNumber(),
                order.getRecipientComplement(),
                order.getRecipientNeighborhood(),
                order.getRecipientCity(),
                order.getRecipientState(),
                items,
                order.getCreatedAt(),
                order.getCouponCode(),
                order.getDiscountAmount(),
                order.canReceivePayment(),
                toOffset(order.getPaymentDeadline()),
                bling,
                order.getChannel(),
                order.getCustomerName(),
                order.getPaymentMethod(),
                customer,
                payment
        );
    }

    private OrderItemOutput toItemOutput(OrderItem item) {
        ProductVariant variant = item.getVariant();
        if (variant == null) {
            return new OrderItemOutput(item.getId(), null, item.getProductName(), item.getSize(), item.getColor(),
                    item.getQuantity(), item.getUnitPrice(), item.getSku(), item.getGtin(), item.getListUnitPrice());
        }
        return new OrderItemOutput(
                item.getId(),
                variant.getId(),
                snapshotOr(item.getProductName(), variant.getProduct().getName()),
                snapshotOr(item.getSize(), variant.getSize()),
                snapshotOr(item.getColor(), variant.getColor()),
                item.getQuantity(),
                item.getUnitPrice(),
                snapshotOr(item.getSku(), variant.getSku()),
                snapshotOr(item.getGtin(), variant.getGtin()),
                item.getListUnitPrice()
        );
    }

    /**
     * As datas do pedido são LocalDateTime no fuso da JVM (UTC no container). Sem o offset, o navegador
     * interpretaria o valor como horário local do cliente e mostraria o prazo deslocado (ex.: +3h no Brasil).
     */
    private static OffsetDateTime toOffset(LocalDateTime value) {
        return value == null ? null : value.atZone(ZoneId.systemDefault()).toOffsetDateTime();
    }

    private static String snapshotOr(String snapshot, String current) {
        return snapshot != null && !snapshot.isBlank() ? snapshot : current;
    }
}