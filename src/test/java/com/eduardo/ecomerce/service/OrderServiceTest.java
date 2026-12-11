package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.address.Address;
import com.eduardo.ecomerce.domain.address.AddressRepository;
import com.eduardo.ecomerce.domain.cart.Cart;
import com.eduardo.ecomerce.domain.cart.CartRepository;
import com.eduardo.ecomerce.domain.cartitem.CartItem;
import com.eduardo.ecomerce.domain.cartitem.CartItemRepository;
import com.eduardo.ecomerce.domain.coupon.Coupon;
import com.eduardo.ecomerce.domain.order.Order;
import com.eduardo.ecomerce.domain.order.OrderRepository;
import com.eduardo.ecomerce.domain.order.OrderStatus;
import com.eduardo.ecomerce.domain.order.OrderChannel;
import com.eduardo.ecomerce.domain.order.PaymentProvider;
import com.eduardo.ecomerce.domain.orderitem.OrderItem;
import com.eduardo.ecomerce.dto.output.orderitem.OrderItemOutput;
import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.dto.input.order.CreateOrderInput;
import com.eduardo.ecomerce.dto.output.order.OrderOutput;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.shipping.ShippingOutput;
import com.eduardo.ecomerce.email.EmailService;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import com.eduardo.ecomerce.infra.shipping.FreeShippingPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Spy;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProductVariantRepository productVariantRepository;

    @Mock
    private AddressRepository addressRepository;

    @Mock
    private ShippingService shippingService;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private CouponService couponService;

    @Mock
    private EmailService emailService;

    @Spy
    private FreeShippingPolicy freeShippingPolicy = new FreeShippingPolicy(new BigDecimal("199.00"), Set.of("PAC", "SEDEX"));

    @InjectMocks
    private OrderService orderService;

    private Address address;
    private CreateOrderInput input;

    private Address buildAddress(UUID id) {
        Address a = new Address();
        a.setId(id);
        a.setCep("15046-806");
        a.setStreet("Rua Teste");
        a.setNumber("100");
        a.setNeighborhood("Centro");
        a.setCity("Rio Preto");
        a.setState("SP");
        return a;
    }

    @Test
    void shouldCreateOrderSuccessfully() {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);
        user.setName("Eduardo");
        user.setEmailVerified(true);

        Cart cart = new Cart();
        cart.setId(cartId);
        cart.setUser(user);

        Product product = new Product();
        product.setName("Vestido Rosa");

        ProductVariant variant = new ProductVariant();
        variant.setId(variantId);
        variant.setProduct(product);
        variant.setSize("P");
        variant.setColor("Rosa");
        variant.setSku("VR-ROSA-P");
        variant.setGtin("7891234567895");
        variant.setPrice(new BigDecimal("29.90"));
        variant.setStock(10);

        CartItem cartItem = new CartItem();
        cartItem.setId(UUID.randomUUID());
        cartItem.setCart(cart);
        cartItem.setVariant(variant);
        cartItem.setQuantity(2);

        address = buildAddress(addressId);
        input = new CreateOrderInput(addressId, "PAC");
        ShippingOutput shipping = new ShippingOutput("PAC", "PAC", new BigDecimal("15.00"), 7);

        Order savedOrder = new Order();
        savedOrder.setId(UUID.randomUUID());
        savedOrder.setUser(user);
        savedOrder.setTotal(new BigDecimal("74.80"));
        savedOrder.setStatus(OrderStatus.PENDING);
        savedOrder.setCreatedAt(LocalDateTime.now());

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of(cartItem));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(addressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(address));
        when(shippingService.calculateByMethod(address.getCep(), input.shippingMethod())).thenReturn(shipping);
        when(orderRepository.save(any(Order.class))).thenReturn(savedOrder);

        OrderOutput output = orderService.create(userId, input);

        assertThat(output.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(output.total()).isEqualByComparingTo(new BigDecimal("74.80"));
        verify(productVariantRepository).save(variant);
        verify(cartItemRepository).deleteByCartId(cartId);

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(orderCaptor.capture());
        OrderItem savedItem = orderCaptor.getValue().getItems().get(0);
        assertThat(savedItem.getProductName()).isEqualTo("Vestido Rosa");
        assertThat(savedItem.getSize()).isEqualTo("P");
        assertThat(savedItem.getColor()).isEqualTo("Rosa");
        assertThat(savedItem.getSku()).isEqualTo("VR-ROSA-P");
        assertThat(savedItem.getGtin()).isEqualTo("7891234567895");
    }

    @Test
    void shouldIncludeShippingPriceInOrderTotal() {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);
        user.setEmailVerified(true);

        Cart cart = new Cart();
        cart.setId(cartId);
        cart.setUser(user);

        Product product = new Product();
        product.setName("Body Bebê");

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("U");
        variant.setPrice(new BigDecimal("40.00"));
        variant.setStock(5);

        CartItem cartItem = new CartItem();
        cartItem.setCart(cart);
        cartItem.setVariant(variant);
        cartItem.setQuantity(1);

        Address a = buildAddress(addressId);
        CreateOrderInput orderInput = new CreateOrderInput(addressId, "SEDEX");
        ShippingOutput shipping = new ShippingOutput("SEDEX", "SEDEX", new BigDecimal("22.50"), 3);

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of(cartItem));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(addressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(a));
        when(shippingService.calculateByMethod(a.getCep(), orderInput.shippingMethod())).thenReturn(shipping);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderOutput output = orderService.create(userId, orderInput);

        assertThat(output.total()).isEqualByComparingTo(new BigDecimal("62.50"));
        assertThat(output.shippingMethod()).isEqualTo("SEDEX");
        assertThat(output.shippingPrice()).isEqualByComparingTo(new BigDecimal("22.50"));
    }

    @Test
    void shouldDecrementStockOnOrderCreation() {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);
        user.setEmailVerified(true);

        Cart cart = new Cart();
        cart.setId(cartId);
        cart.setUser(user);

        Product product = new Product();
        product.setName("Calça Jeans");

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("G");
        variant.setPrice(new BigDecimal("49.90"));
        variant.setStock(5);

        CartItem cartItem = new CartItem();
        cartItem.setCart(cart);
        cartItem.setVariant(variant);
        cartItem.setQuantity(3);

        Address a = buildAddress(addressId);
        CreateOrderInput orderInput = new CreateOrderInput(addressId, "PAC");
        ShippingOutput shipping = new ShippingOutput("PAC", "PAC", BigDecimal.ZERO, 7);

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of(cartItem));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(addressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(a));
        when(shippingService.calculateByMethod(a.getCep(), orderInput.shippingMethod())).thenReturn(shipping);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        orderService.create(userId, orderInput);

        assertThat(variant.getStock()).isEqualTo(2);
    }

    @Test
    void shouldThrowWhenCartIsEmpty() {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();

        Cart cart = new Cart();
        cart.setId(cartId);

        CreateOrderInput orderInput = new CreateOrderInput(UUID.randomUUID(), "PAC");

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of());

        assertThrows(BusinessException.class, () -> orderService.create(userId, orderInput));
    }

    @Test
    void shouldThrowWhenStockInsufficient() {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();

        Cart cart = new Cart();
        cart.setId(cartId);

        Product product = new Product();
        product.setName("Blusa");

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("M");
        variant.setPrice(new BigDecimal("19.90"));
        variant.setStock(1);

        CartItem cartItem = new CartItem();
        cartItem.setCart(cart);
        cartItem.setVariant(variant);
        cartItem.setQuantity(5);

        CreateOrderInput orderInput = new CreateOrderInput(UUID.randomUUID(), "PAC");

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of(cartItem));

        assertThrows(BusinessException.class, () -> orderService.create(userId, orderInput));
    }

    @Test
    void shouldThrowWhenEmailNotVerified() {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);
        user.setEmailVerified(false);

        Cart cart = new Cart();
        cart.setId(cartId);
        cart.setUser(user);

        Product product = new Product();
        product.setName("Meia");

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("U");
        variant.setPrice(new BigDecimal("9.90"));
        variant.setStock(10);

        CartItem cartItem = new CartItem();
        cartItem.setCart(cart);
        cartItem.setVariant(variant);
        cartItem.setQuantity(1);

        CreateOrderInput orderInput = new CreateOrderInput(UUID.randomUUID(), "PAC");

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of(cartItem));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThrows(BusinessException.class, () -> orderService.create(userId, orderInput));

        verify(addressRepository, never()).findByIdAndUserId(any(), any());
    }

    @Test
    void findAllReturnsOrdersFromAllUsers() {
        User firstUser = new User();
        firstUser.setId(UUID.randomUUID());
        User secondUser = new User();
        secondUser.setId(UUID.randomUUID());

        Order firstOrder = orderFor(firstUser);
        Order secondOrder = orderFor(secondUser);
        PageRequest pageable = PageRequest.of(0, 20);
        when(orderRepository.findAll(pageable))
                .thenReturn(new PageImpl<>(List.of(firstOrder, secondOrder), pageable, 2));

        PageResponse<OrderOutput> result = orderService.findAll(pageable);

        assertThat(result.content()).extracting(OrderOutput::userId)
                .containsExactly(firstUser.getId(), secondUser.getId());
        verify(orderRepository).findAll(pageable);
    }

    @Test
    void findAll_admin_trazInformacoesDoBling() {
        User user = new User();
        user.setId(UUID.randomUUID());
        Order order = orderFor(user);
        order.setStatus(OrderStatus.PAID);
        order.setBlingSyncStatus(com.eduardo.ecomerce.domain.order.BlingSyncStatus.FAILED);
        order.setBlingOrderId(999L);
        order.setBlingSyncAttempts(2);
        order.setBlingSyncError("HTTP 400: produto inválido");
        LocalDateTime syncedAt = LocalDateTime.of(2026, 10, 19, 16, 0);
        order.setBlingSyncedAt(syncedAt);
        PageRequest pageable = PageRequest.of(0, 20);
        when(orderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));

        OrderOutput output = orderService.findAll(pageable).content().get(0);

        assertThat(output.bling()).isNotNull();
        assertThat(output.bling().status()).isEqualTo(com.eduardo.ecomerce.domain.order.BlingSyncStatus.FAILED);
        assertThat(output.bling().blingOrderId()).isEqualTo(999L);
        assertThat(output.bling().attempts()).isEqualTo(2);
        assertThat(output.bling().error()).isEqualTo("HTTP 400: produto inválido");
        assertThat(output.bling().syncedAt()).isEqualTo(syncedAt);
    }

    @Test
    void findByUserId_cliente_naoExpoeInformacoesDoBling() {
        User user = new User();
        user.setId(UUID.randomUUID());
        Order order = orderFor(user);
        order.setBlingSyncStatus(com.eduardo.ecomerce.domain.order.BlingSyncStatus.FAILED);
        order.setBlingSyncError("erro interno do Bling");
        PageRequest pageable = PageRequest.of(0, 20);
        when(userRepository.existsById(user.getId())).thenReturn(true);
        when(orderRepository.findByUserId(user.getId(), pageable))
                .thenReturn(new PageImpl<>(List.of(order), pageable, 1));

        OrderOutput output = orderService.findByUserId(user.getId(), pageable).content().get(0);

        assertThat(output.bling()).isNull();
        assertThat(output.customer()).isNull();
        assertThat(output.payment()).isNull();
    }

    @Test
    void findAll_admin_trazContatoDoCliente() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("cliente@example.com");
        Order order = orderFor(user);
        order.setChannel(OrderChannel.SITE);
        order.setCustomerPhone("17996247172");
        order.setCustomerDocument("12345678909");
        PageRequest pageable = PageRequest.of(0, 20);
        when(orderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));

        OrderOutput output = orderService.findAll(pageable).content().get(0);

        assertThat(output.customer()).isNotNull();
        assertThat(output.customer().email()).isEqualTo("cliente@example.com");
        assertThat(output.customer().phone()).isEqualTo("17996247172");
        assertThat(output.customer().document()).isEqualTo("12345678909");
    }

    @Test
    void findAll_admin_vendaLocal_naoExpoeEmailDoAdmin() {
        User admin = new User();
        admin.setId(UUID.randomUUID());
        admin.setEmail("admin@gabikids.com");
        Order order = orderFor(admin);
        order.setChannel(OrderChannel.LOCAL);
        order.setCustomerPhone("17999990000");
        PageRequest pageable = PageRequest.of(0, 20);
        when(orderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));

        OrderOutput output = orderService.findAll(pageable).content().get(0);

        assertThat(output.customer().email()).isNull();
        assertThat(output.customer().phone()).isEqualTo("17999990000");
        assertThat(output.payment().provider()).isNull();
    }

    @Test
    void findAll_admin_trazProvedorEParcelas() {
        User user = new User();
        user.setId(UUID.randomUUID());
        Order order = orderFor(user);
        order.setChannel(OrderChannel.SITE);
        order.setPaymentProvider(PaymentProvider.INFINITEPAY);
        order.setPaymentStatus("approved");
        order.setPaymentInstallments(3);
        PageRequest pageable = PageRequest.of(0, 20);
        when(orderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));

        OrderOutput output = orderService.findAll(pageable).content().get(0);

        assertThat(output.payment()).isNotNull();
        assertThat(output.payment().provider()).isEqualTo(PaymentProvider.INFINITEPAY);
        assertThat(output.payment().installments()).isEqualTo(3);
    }

    @Test
    void findAll_admin_pagamentoNaoIniciado_semProvedor() {
        User user = new User();
        user.setId(UUID.randomUUID());
        Order order = orderFor(user);
        order.setChannel(OrderChannel.SITE);
        order.setPaymentStatus(null);
        PageRequest pageable = PageRequest.of(0, 20);
        when(orderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));

        OrderOutput output = orderService.findAll(pageable).content().get(0);

        assertThat(output.payment().provider()).isNull();
        assertThat(output.payment().installments()).isNull();
    }

    @Test
    void findByIdForAdmin_encontrado_trazBling() {
        User user = new User();
        user.setId(UUID.randomUUID());
        Order order = orderFor(user);
        order.setBlingSyncStatus(com.eduardo.ecomerce.domain.order.BlingSyncStatus.SENT);
        order.setBlingOrderId(999L);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        OrderOutput output = orderService.findByIdForAdmin(order.getId());

        assertThat(output.id()).isEqualTo(order.getId());
        assertThat(output.bling().status()).isEqualTo(com.eduardo.ecomerce.domain.order.BlingSyncStatus.SENT);
        assertThat(output.bling().blingOrderId()).isEqualTo(999L);
    }

    @Test
    void findByIdForAdmin_inexistente_lancaResourceNotFound() {
        UUID id = UUID.randomUUID();
        when(orderRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> orderService.findByIdForAdmin(id));
    }

    private Order orderFor(User user) {
        Order order = new Order();
        order.setId(UUID.randomUUID());
        order.setUser(user);
        order.setTotal(BigDecimal.TEN);
        order.setStatus(OrderStatus.PENDING);
        order.setCreatedAt(LocalDateTime.now());
        return order;
    }

    @Test
    void shouldSendNewOrderNotificationOnOrderCreation() {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();
        UUID addressId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);
        user.setName("Eduardo");
        user.setEmail("eduardo@example.com");
        user.setEmailVerified(true);

        Cart cart = new Cart();
        cart.setId(cartId);
        cart.setUser(user);

        Product product = new Product();
        product.setName("Vestido Rosa");

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("P");
        variant.setPrice(new BigDecimal("29.90"));
        variant.setStock(10);

        CartItem cartItem = new CartItem();
        cartItem.setCart(cart);
        cartItem.setVariant(variant);
        cartItem.setQuantity(2);

        Address a = buildAddress(addressId);
        CreateOrderInput orderInput = new CreateOrderInput(addressId, "PAC");
        ShippingOutput shipping = new ShippingOutput("PAC", "PAC", new BigDecimal("15.00"), 7);

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of(cartItem));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(addressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(a));
        when(shippingService.calculateByMethod(a.getCep(), orderInput.shippingMethod())).thenReturn(shipping);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        orderService.create(userId, orderInput);

        ArgumentCaptor<OrderOutput> outputCaptor = ArgumentCaptor.forClass(OrderOutput.class);
        verify(emailService).sendNewOrderNotification(outputCaptor.capture(), eq("eduardo@example.com"));
        assertThat(outputCaptor.getValue().total()).isEqualByComparingTo(new BigDecimal("74.80"));

    }

    @Test
    void shouldNotSendNotificationWhenCartIsEmpty() {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();

        Cart cart = new Cart();
        cart.setId(cartId);

        CreateOrderInput orderInput = new CreateOrderInput(UUID.randomUUID(), "PAC");

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of());

        assertThrows(BusinessException.class, () -> orderService.create(userId, orderInput));

        verify(emailService, never()).sendNewOrderNotification(any(), any());
    }

    private UUID stubCheckoutWithCoupon(UUID addressId, String unitPrice, int quantity, String shippingPrice) {
        UUID userId = UUID.randomUUID();
        UUID cartId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);
        user.setName("Eduardo");
        user.setEmail("eduardo@example.com");
        user.setEmailVerified(true);

        Cart cart = new Cart();
        cart.setId(cartId);
        cart.setUser(user);

        Product product = new Product();
        product.setName("Conjunto Verão");

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("4");
        variant.setPrice(new BigDecimal(unitPrice));
        variant.setStock(10);

        CartItem cartItem = new CartItem();
        cartItem.setCart(cart);
        cartItem.setVariant(variant);
        cartItem.setQuantity(quantity);

        Address a = buildAddress(addressId);
        ShippingOutput shipping = new ShippingOutput("PAC", "PAC", new BigDecimal(shippingPrice), 7);

        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cartId)).thenReturn(List.of(cartItem));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(addressRepository.findByIdAndUserId(addressId, userId)).thenReturn(Optional.of(a));
        when(shippingService.calculateByMethod(a.getCep(), "PAC")).thenReturn(shipping);

        return userId;
    }

    @Test
    void shouldApplyCouponDiscountOnProductsSubtotalOnly() {
        UUID addressId = UUID.randomUUID();
        UUID userId = stubCheckoutWithCoupon(addressId, "50.00", 2, "20.00");

        Coupon coupon = new Coupon();
        coupon.setCode("TESTE10");
        coupon.setDiscountPercent(new BigDecimal("10.00"));

        when(couponService.resolveForOrder("teste10", userId)).thenReturn(coupon);
        when(couponService.calculateDiscount(any(), any())).thenCallRealMethod();
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderOutput output = orderService.create(userId, new CreateOrderInput(addressId, "PAC", "teste10"));

        // subtotal 100,00 − 10% (10,00) + frete 20,00 = 110,00
        verify(couponService).calculateDiscount(eq(new BigDecimal("100.00")), eq(new BigDecimal("10.00")));
        assertThat(output.discountAmount()).isEqualByComparingTo("10.00");
        assertThat(output.total()).isEqualByComparingTo("110.00");
        assertThat(output.couponCode()).isEqualTo("TESTE10");
        assertThat(output.shippingPrice()).isEqualByComparingTo("20.00");

        ArgumentCaptor<Order> saved = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(saved.capture());
        assertThat(saved.getValue().getCoupon()).isSameAs(coupon);
    }

    @Test
    void shouldIgnoreBlankCouponCode() {
        UUID addressId = UUID.randomUUID();
        UUID userId = stubCheckoutWithCoupon(addressId, "50.00", 2, "20.00");
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderOutput output = orderService.create(userId, new CreateOrderInput(addressId, "PAC", "   "));

        verify(couponService, never()).resolveForOrder(any(), any());
        assertThat(output.couponCode()).isNull();
        assertThat(output.discountAmount()).isEqualByComparingTo("0");
        assertThat(output.total()).isEqualByComparingTo("120.00");
    }

    @Test
    void shouldCreateOrderWithoutCouponWhenFieldIsNull() {
        UUID addressId = UUID.randomUUID();
        UUID userId = stubCheckoutWithCoupon(addressId, "50.00", 1, "15.00");
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderOutput output = orderService.create(userId, new CreateOrderInput(addressId, "PAC"));

        verify(couponService, never()).resolveForOrder(any(), any());
        assertThat(output.discountAmount()).isEqualByComparingTo("0");
        assertThat(output.total()).isEqualByComparingTo("65.00");
    }

    @Test
    void shouldNotTouchStockOrSaveOrderWhenCouponIsInvalid() {
        UUID addressId = UUID.randomUUID();
        UUID userId = stubCheckoutWithCoupon(addressId, "50.00", 2, "20.00");
        when(couponService.resolveForOrder("errado", userId))
                .thenThrow(new BusinessException("Cupom inválido ou expirado"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> orderService.create(userId, new CreateOrderInput(addressId, "PAC", "errado")));

        assertThat(ex.getMessage()).isEqualTo("Cupom inválido ou expirado");
        verify(productVariantRepository, never()).save(any());
        verify(orderRepository, never()).save(any());
        verify(cartItemRepository, never()).deleteByCartId(any());
        verify(emailService, never()).sendNewOrderNotification(any(), any());
    }

    @Test
    void shouldFallBackToVariantWhenOrderItemHasNoSnapshot() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);

        Product product = new Product();
        product.setName("Short Moletinho");

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("4");
        variant.setColor("Rosa Neon");
        variant.setSku("SM-ROSA-4");
        variant.setGtin("7891234567895");

        Order order = new Order();
        order.setId(orderId);
        order.setUser(user);
        order.setTotal(new BigDecimal("34.99"));
        order.setStatus(OrderStatus.PENDING);
        order.setCreatedAt(LocalDateTime.now());

        OrderItem item = new OrderItem();
        item.setId(UUID.randomUUID());
        item.setOrder(order);
        item.setVariant(variant);
        item.setQuantity(1);
        item.setUnitPrice(new BigDecimal("34.99"));
        order.setItems(List.of(item));

        when(orderRepository.findByIdAndUserId(orderId, userId)).thenReturn(Optional.of(order));

        OrderOutput output = orderService.findByUserIdAndOrderId(userId, orderId);

        assertThat(output.items()).hasSize(1);
        assertThat(output.items().get(0).sku()).isEqualTo("SM-ROSA-4");
        assertThat(output.items().get(0).gtin()).isEqualTo("7891234567895");
        assertThat(output.items().get(0).color()).isEqualTo("Rosa Neon");
        assertThat(output.items().get(0).size()).isEqualTo("4");
    }

    @Test
    void shouldPreferOrderItemSnapshotOverCurrentVariantData() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();

        User user = new User();
        user.setId(userId);

        Product product = new Product();
        product.setName("Short Moletinho (nome novo no Bling)");

        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("6");
        variant.setColor("Azul");
        variant.setSku("SKU-NOVO");
        variant.setGtin("7890000000000");

        Order order = new Order();
        order.setId(orderId);
        order.setUser(user);
        order.setTotal(new BigDecimal("34.99"));
        order.setStatus(OrderStatus.PAID);
        order.setCreatedAt(LocalDateTime.now());

        OrderItem item = new OrderItem();
        item.setId(UUID.randomUUID());
        item.setOrder(order);
        item.setVariant(variant);
        item.setQuantity(1);
        item.setUnitPrice(new BigDecimal("34.99"));
        item.setProductName("Short Moletinho");
        item.setSize("4");
        item.setColor("Rosa Neon");
        item.setSku("SM-ROSA-4");
        item.setGtin("7891234567895");
        order.setItems(List.of(item));

        when(orderRepository.findByIdAndUserId(orderId, userId)).thenReturn(Optional.of(order));

        OrderOutput output = orderService.findByUserIdAndOrderId(userId, orderId);

        OrderItemOutput itemOutput = output.items().get(0);
        assertThat(itemOutput.productName()).isEqualTo("Short Moletinho");
        assertThat(itemOutput.size()).isEqualTo("4");
        assertThat(itemOutput.color()).isEqualTo("Rosa Neon");
        assertThat(itemOutput.sku()).isEqualTo("SM-ROSA-4");
        assertThat(itemOutput.gtin()).isEqualTo("7891234567895");
    }

    // ---------- issue #7: cancelamento pelo cliente e campos de pagamento ----------

    private Order pendingOrderFor(UUID userId, String paymentId, String paymentStatus) {
        User user = new User();
        user.setId(userId);
        Product product = new Product();
        product.setName("Vestido");
        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setStock(3);
        Order order = new Order();
        order.setId(UUID.randomUUID());
        order.setUser(user);
        order.setTotal(new BigDecimal("80.00"));
        order.setStatus(OrderStatus.PENDING);
        order.setPaymentId(paymentId);
        order.setPaymentStatus(paymentStatus);
        order.setCreatedAt(LocalDateTime.now());
        OrderItem item = new OrderItem();
        item.setId(UUID.randomUUID());
        item.setOrder(order);
        item.setVariant(variant);
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("40.00"));
        item.setProductName("Vestido");
        order.setItems(new java.util.ArrayList<>(List.of(item)));
        return order;
    }

    @Test
    void cancelByCustomer_semPagamento_cancelaEDevolveEstoque() {
        UUID userId = UUID.randomUUID();
        Order order = pendingOrderFor(userId, null, null);
        when(orderRepository.findByIdAndUserIdForUpdate(order.getId(), userId)).thenReturn(Optional.of(order));

        OrderOutput output = orderService.cancelByCustomer(userId, order.getId());

        assertThat(output.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(output.canPay()).isFalse();
        assertThat(order.getItems().get(0).getVariant().getStock()).isEqualTo(5);
        verify(orderRepository).save(order);
    }

    @Test
    void cancelByCustomer_aposPagamentoRecusado_cancelaEDevolveEstoque() {
        UUID userId = UUID.randomUUID();
        Order order = pendingOrderFor(userId, "pay-1", "rejected");
        when(orderRepository.findByIdAndUserIdForUpdate(order.getId(), userId)).thenReturn(Optional.of(order));

        OrderOutput output = orderService.cancelByCustomer(userId, order.getId());

        assertThat(output.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getItems().get(0).getVariant().getStock()).isEqualTo(5);
        verify(orderRepository).save(order);
    }

    @Test
    void cancelByCustomer_comPagamentoAtivo_lancaExcecaoSemAlterar() {
        UUID userId = UUID.randomUUID();
        Order order = pendingOrderFor(userId, "pay-1", "pending");
        when(orderRepository.findByIdAndUserIdForUpdate(order.getId(), userId)).thenReturn(Optional.of(order));

        assertThrows(BusinessException.class, () -> orderService.cancelByCustomer(userId, order.getId()));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.getItems().get(0).getVariant().getStock()).isEqualTo(3);
        verify(orderRepository, never()).save(any());
    }

    @Test
    void toOutput_pedidoPendingAposRecusaDentroDaJanela_canPayTrueComPrazo() {
        UUID userId = UUID.randomUUID();
        Order order = pendingOrderFor(userId, "pay-1", "rejected");
        when(orderRepository.findByIdAndUserId(order.getId(), userId)).thenReturn(Optional.of(order));

        OrderOutput output = orderService.findByUserIdAndOrderId(userId, order.getId());

        assertThat(output.canPay()).isTrue();
        // o prazo sai com offset para o navegador converter corretamente para o fuso do cliente
        assertThat(output.paymentDeadline()).isNotNull();
        assertThat(output.paymentDeadline().getOffset()).isNotNull();
        assertThat(output.paymentDeadline().toLocalDateTime())
                .isEqualTo(order.getCreatedAt().plusMinutes(Order.PAYMENT_WINDOW_MINUTES));
        assertThat(output.paymentDeadline().toInstant())
                .isEqualTo(order.getPaymentDeadline().atZone(java.time.ZoneId.systemDefault()).toInstant());
    }

    @Test
    void toOutput_pedidoComPagamentoEmAndamento_canPayFalse() {
        UUID userId = UUID.randomUUID();
        Order order = pendingOrderFor(userId, "pay-1", "pending");
        when(orderRepository.findByIdAndUserId(order.getId(), userId)).thenReturn(Optional.of(order));

        OrderOutput output = orderService.findByUserIdAndOrderId(userId, order.getId());

        assertThat(output.canPay()).isFalse();
    }

    @Test
    void toOutput_pedidoSemCreatedAt_paymentDeadlineNulo() {
        UUID userId = UUID.randomUUID();
        Order order = pendingOrderFor(userId, null, null);
        order.setCreatedAt(null);
        when(orderRepository.findByIdAndUserId(order.getId(), userId)).thenReturn(Optional.of(order));

        OrderOutput output = orderService.findByUserIdAndOrderId(userId, order.getId());

        assertThat(output.paymentDeadline()).isNull();
        assertThat(output.canPay()).isFalse();
    }

    @Test
    void toOutput_pedidoForaDaJanela_canPayFalse() {
        UUID userId = UUID.randomUUID();
        Order order = pendingOrderFor(userId, null, null);
        order.setCreatedAt(LocalDateTime.now().minusMinutes(Order.PAYMENT_WINDOW_MINUTES + 1));
        when(orderRepository.findByIdAndUserId(order.getId(), userId)).thenReturn(Optional.of(order));

        OrderOutput output = orderService.findByUserIdAndOrderId(userId, order.getId());

        assertThat(output.canPay()).isFalse();
    }

    // ---------- frete grátis a partir de R$ 199 ----------

    @Test
    void freteGratis_produtosAcimaDe199_freteZeroETotalIgualAoSubtotal() {
        UUID addressId = UUID.randomUUID();
        UUID userId = stubCheckoutWithCoupon(addressId, "105.00", 2, "25.50");
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderOutput output = orderService.create(userId, new CreateOrderInput(addressId, "PAC"));

        assertThat(output.shippingPrice()).isEqualByComparingTo("0");
        assertThat(output.total()).isEqualByComparingTo("210.00");
    }

    @Test
    void freteGratis_exatamente199_ganhaFreteGratis() {
        UUID addressId = UUID.randomUUID();
        UUID userId = stubCheckoutWithCoupon(addressId, "199.00", 1, "25.50");
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderOutput output = orderService.create(userId, new CreateOrderInput(addressId, "PAC"));

        assertThat(output.shippingPrice()).isEqualByComparingTo("0");
        assertThat(output.total()).isEqualByComparingTo("199.00");
    }

    @Test
    void freteGratis_cupomDerrubaAbaixoDe199_cobraFrete() {
        UUID addressId = UUID.randomUUID();
        UUID userId = stubCheckoutWithCoupon(addressId, "105.00", 2, "25.50");

        Coupon coupon = new Coupon();
        coupon.setCode("DEZ");
        coupon.setDiscountPercent(new BigDecimal("10.00"));
        when(couponService.resolveForOrder("DEZ", userId)).thenReturn(coupon);
        when(couponService.calculateDiscount(any(), any())).thenCallRealMethod();
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderOutput output = orderService.create(userId, new CreateOrderInput(addressId, "PAC", "DEZ"));

        // 210,00 - 21,00 = 189,00 em produtos: abaixo de 199, frete cobrado
        assertThat(output.shippingPrice()).isEqualByComparingTo("25.50");
        assertThat(output.total()).isEqualByComparingTo("214.50");
    }

    @Test
    void freteGratis_abaixoDe199_mantemFreteNormal() {
        UUID addressId = UUID.randomUUID();
        UUID userId = stubCheckoutWithCoupon(addressId, "75.00", 2, "25.50");
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderOutput output = orderService.create(userId, new CreateOrderInput(addressId, "PAC"));

        assertThat(output.shippingPrice()).isEqualByComparingTo("25.50");
        assertThat(output.total()).isEqualByComparingTo("175.50");
    }
}
