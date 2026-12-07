package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.cart.Cart;
import com.eduardo.ecomerce.domain.cart.CartRepository;
import com.eduardo.ecomerce.domain.cartitem.CartItem;
import com.eduardo.ecomerce.domain.cartitem.CartItemRepository;
import com.eduardo.ecomerce.domain.order.Order;
import com.eduardo.ecomerce.domain.order.OrderRepository;
import com.eduardo.ecomerce.domain.orderitem.OrderItem;
import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.dto.input.cartitem.CartItemInput;
import com.eduardo.ecomerce.dto.output.cart.CartOutput;
import com.eduardo.ecomerce.dto.output.cart.ReorderOutput;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProductVariantRepository productVariantRepository;

    @Mock
    private OrderRepository orderRepository;

    @InjectMocks
    private CartService cartService;

    @Test
    void shouldAddItemSuccessfully() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        CartItemInput input = new CartItemInput(variantId, 2);

        Product product = new Product();
        product.setActive(true);

        ProductVariant variant = new ProductVariant();
        variant.setId(variantId);
        variant.setProduct(product);
        variant.setSize("M");
        variant.setColor("Preto");
        variant.setPrice(new BigDecimal("29.90"));
        variant.setStock(10);

        User user = new User();
        user.setId(userId);

        Cart cart = new Cart();
        cart.setId(UUID.randomUUID());
        cart.setUser(user);
        cart.setCreatedAt(LocalDateTime.now());

        CartItem savedItem = new CartItem();
        savedItem.setId(UUID.randomUUID());
        savedItem.setCart(cart);
        savedItem.setVariant(variant);
        savedItem.setQuantity(2);

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(variant));
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartIdAndVariantId(cart.getId(), variantId)).thenReturn(Optional.empty());
        when(cartItemRepository.save(any(CartItem.class))).thenReturn(savedItem);
        when(cartItemRepository.findByCartId(cart.getId())).thenReturn(List.of(savedItem));

        CartOutput output = cartService.addItem(userId, input);

        assertThat(output.items()).hasSize(1);
        assertThat(output.items().get(0).quantity()).isEqualTo(2);
        assertThat(output.items().get(0).size()).isEqualTo("M");
        assertThat(output.items().get(0).color()).isEqualTo("Preto");
    }

    @Test
    void shouldThrowWhenProductInactive() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        CartItemInput input = new CartItemInput(variantId, 1);

        Product product = new Product();
        product.setActive(false);

        ProductVariant variant = new ProductVariant();
        variant.setId(variantId);
        variant.setProduct(product);
        variant.setStock(5);

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(variant));

        assertThrows(BusinessException.class, () -> cartService.addItem(userId, input));
    }

    @Test
    void shouldThrowWhenNoStock() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        CartItemInput input = new CartItemInput(variantId, 1);

        Product product = new Product();
        product.setActive(true);

        ProductVariant variant = new ProductVariant();
        variant.setId(variantId);
        variant.setProduct(product);
        variant.setStock(0);

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(variant));

        assertThrows(BusinessException.class, () -> cartService.addItem(userId, input));
    }

    @Test
    void shouldThrowWhenQuantityIsZero() {
        UUID userId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();
        CartItemInput input = new CartItemInput(variantId, 0);

        assertThrows(BusinessException.class, () -> cartService.addItem(userId, input));
    }

    // ---------- Refazer pedido ----------

    private static ProductVariant reorderVariant(boolean active, int stock) {
        Product product = new Product();
        product.setActive(active);
        product.setName("Conjunto Verão");
        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setSize("4");
        variant.setPrice(new BigDecimal("89.90"));
        variant.setStock(stock);
        return variant;
    }

    private static OrderItem reorderItem(ProductVariant variant, int quantity) {
        OrderItem item = new OrderItem();
        item.setVariant(variant);
        item.setQuantity(quantity);
        item.setProductName("Conjunto Verão");
        item.setSize("4");
        return item;
    }

    private static Cart reorderCart(UUID userId) {
        User user = new User();
        user.setId(userId);
        Cart cart = new Cart();
        cart.setId(UUID.randomUUID());
        cart.setUser(user);
        cart.setCreatedAt(LocalDateTime.now());
        return cart;
    }

    @Test
    void shouldRestoreOrderItemsIntoCart() {
        UUID userId = UUID.randomUUID();
        Cart cart = reorderCart(userId);
        ProductVariant variant = reorderVariant(true, 10);
        Order order = new Order();
        order.getItems().add(reorderItem(variant, 2));
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdAndUserId(orderId, userId)).thenReturn(Optional.of(order));
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartIdAndVariantId(cart.getId(), variant.getId())).thenReturn(Optional.empty());
        when(cartItemRepository.findByCartId(cart.getId())).thenReturn(List.of());

        ReorderOutput output = cartService.addItemsFromOrder(userId, orderId);

        ArgumentCaptor<CartItem> captor = ArgumentCaptor.forClass(CartItem.class);
        verify(cartItemRepository).save(captor.capture());
        assertThat(captor.getValue().getVariant()).isSameAs(variant);
        assertThat(captor.getValue().getQuantity()).isEqualTo(2);
        assertThat(output.unavailable()).isEmpty();
    }

    @Test
    void shouldCapQuantityByStockAndReportPartialItem() {
        UUID userId = UUID.randomUUID();
        Cart cart = reorderCart(userId);
        ProductVariant variant = reorderVariant(true, 1);
        Order order = new Order();
        order.getItems().add(reorderItem(variant, 3));
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdAndUserId(orderId, userId)).thenReturn(Optional.of(order));
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartIdAndVariantId(cart.getId(), variant.getId())).thenReturn(Optional.empty());
        when(cartItemRepository.findByCartId(cart.getId())).thenReturn(List.of());

        ReorderOutput output = cartService.addItemsFromOrder(userId, orderId);

        ArgumentCaptor<CartItem> captor = ArgumentCaptor.forClass(CartItem.class);
        verify(cartItemRepository).save(captor.capture());
        assertThat(captor.getValue().getQuantity()).isEqualTo(1);
        assertThat(output.unavailable()).singleElement().satisfies(item -> {
            assertThat(item.requested()).isEqualTo(3);
            assertThat(item.available()).isEqualTo(1);
        });
    }

    @Test
    void shouldSkipSoldOutAndInactiveItems() {
        UUID userId = UUID.randomUUID();
        Cart cart = reorderCart(userId);
        Order order = new Order();
        order.getItems().add(reorderItem(reorderVariant(true, 0), 1));
        order.getItems().add(reorderItem(reorderVariant(false, 5), 1));
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdAndUserId(orderId, userId)).thenReturn(Optional.of(order));
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartId(cart.getId())).thenReturn(List.of());

        ReorderOutput output = cartService.addItemsFromOrder(userId, orderId);

        verify(cartItemRepository, never()).save(any());
        assertThat(output.unavailable()).hasSize(2).allSatisfy(item -> assertThat(item.available()).isZero());
    }

    @Test
    void shouldKeepBiggerQuantityAlreadyInCart() {
        UUID userId = UUID.randomUUID();
        Cart cart = reorderCart(userId);
        ProductVariant variant = reorderVariant(true, 10);
        CartItem existing = new CartItem();
        existing.setCart(cart);
        existing.setVariant(variant);
        existing.setQuantity(4);
        Order order = new Order();
        order.getItems().add(reorderItem(variant, 2));
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdAndUserId(orderId, userId)).thenReturn(Optional.of(order));
        when(cartRepository.findByUserId(userId)).thenReturn(Optional.of(cart));
        when(cartItemRepository.findByCartIdAndVariantId(cart.getId(), variant.getId())).thenReturn(Optional.of(existing));
        when(cartItemRepository.findByCartId(cart.getId())).thenReturn(List.of(existing));

        ReorderOutput output = cartService.addItemsFromOrder(userId, orderId);

        verify(cartItemRepository, never()).save(any());
        assertThat(existing.getQuantity()).isEqualTo(4);
        assertThat(output.unavailable()).isEmpty();
    }

    @Test
    void shouldNotReorderAnotherCustomersOrder() {
        UUID userId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findByIdAndUserId(orderId, userId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> cartService.addItemsFromOrder(userId, orderId));
        verify(cartItemRepository, never()).save(any());
    }
}
