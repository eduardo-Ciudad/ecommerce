package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.cart.Cart;
import com.eduardo.ecomerce.domain.cart.CartRepository;
import com.eduardo.ecomerce.domain.cartitem.CartItem;
import com.eduardo.ecomerce.domain.cartitem.CartItemRepository;
import com.eduardo.ecomerce.domain.order.Order;
import com.eduardo.ecomerce.domain.order.OrderRepository;
import com.eduardo.ecomerce.domain.orderitem.OrderItem;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRepository;
import com.eduardo.ecomerce.dto.input.cartitem.CartItemInput;
import com.eduardo.ecomerce.dto.output.cart.CartOutput;
import com.eduardo.ecomerce.dto.output.cart.ReorderOutput;
import com.eduardo.ecomerce.dto.output.cart.ReorderUnavailableItemOutput;
import com.eduardo.ecomerce.dto.output.cartitem.CartItemOutput;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import com.eduardo.ecomerce.infra.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.rmi.server.UID;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final UserRepository userRepository;
    private final ProductVariantRepository productVariantRepository;
    private final OrderRepository orderRepository;

    @Transactional
    public CartOutput findByUserId(UUID userId) {
        Cart cart = cartRepository.findByUserId(userId)
                .orElseGet(() -> createCart(userId));
        return toOutput(cart);
    }

    @Transactional
    public CartOutput addItem(UUID userId, CartItemInput input) {
        if (input.quantity() <= 0) {
            throw new BusinessException("Quantidade deve ser maior que zero");
        }

        ProductVariant variant = productVariantRepository.findById(input.variantId())
                .orElseThrow(() -> new ResourceNotFoundException("Variante não encontrada"));

        if (!variant.getProduct().getActive()) {
            throw new BusinessException("Produto inativo não pode ser adicionado ao carrinho");
        }

        if (variant.getStock() <= 0) {
            throw new BusinessException("Variante sem estoque");
        }

        Cart cart = cartRepository.findByUserId(userId)
                .orElseGet(() -> createCart(userId));

        Optional<CartItem> existingItemOpt = cartItemRepository.findByCartIdAndVariantId(cart.getId(), variant.getId());

        if (existingItemOpt.isPresent()) {
            CartItem existingItem = existingItemOpt.get();
            int newQuantity = existingItem.getQuantity() + input.quantity();
            if (newQuantity > variant.getStock()) {
                throw new BusinessException("Quantidade solicitada indisponível em estoque");
            }
            existingItem.setQuantity(newQuantity);
            cartItemRepository.save(existingItem);
        } else {
            CartItem newItem = new CartItem();
            newItem.setCart(cart);
            newItem.setVariant(variant);
            newItem.setQuantity(input.quantity());
            cartItemRepository.save(newItem);
        }

        log.info("Item adicionado ao carrinho — usuário: {}, variant: {}, quantidade: {}", userId, input.variantId(), input.quantity());
        return toOutput(cart);
    }

    @Transactional
    public CartOutput updateItem(UUID itemId, Integer quantity) {

        UUID userId = SecurityUtils.getAuthenticatedUserId();

        CartItem item = cartItemRepository.findByIdAndCartUserId(itemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Item não encontrado"));

        if (quantity <= 0) {
            throw new BusinessException("Quantidade deve ser maior que zero");
        }

        if (quantity > item.getVariant().getStock()) {
            throw new BusinessException("Estoque insuficiente");
        }

        item.setQuantity(quantity);
        cartItemRepository.save(item);
        log.info("Item do carrinho atualizado — itemId: {}, nova quantidade: {}", itemId, quantity);

        return toOutput(item.getCart());
    }


    @Transactional
    public void removeItem(UUID itemId) {
        UUID userId = SecurityUtils.getAuthenticatedUserId();

        CartItem item = cartItemRepository.findByIdAndCartUserId(itemId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Item do carrinho não encontrado"));

        cartItemRepository.delete(item);
        log.info("Item removido do carrinho — itemId: {}", itemId);
    }


    @Transactional
    public ReorderOutput addItemsFromOrder(UUID userId, UUID orderId) {
        Order order = orderRepository.findByIdAndUserId(orderId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado"));

        Cart cart = cartRepository.findByUserId(userId)
                .orElseGet(() -> createCart(userId));

        List<ReorderUnavailableItemOutput> unavailable = new ArrayList<>();
        for (OrderItem orderItem : order.getItems()) {
            int requested = orderItem.getQuantity();
            int available = restoreItem(cart, orderItem.getVariant(), requested);
            if (available < requested) {
                unavailable.add(new ReorderUnavailableItemOutput(
                        orderItem.getProductName(), orderItem.getSize(), orderItem.getColor(), requested, available));
            }
        }

        log.info("Pedido refeito no carrinho — usuário: {}, orderId: {}, indisponíveis: {}", userId, orderId, unavailable.size());
        return new ReorderOutput(toOutput(cart), unavailable);
    }

    private int restoreItem(Cart cart, ProductVariant variant, int requested) {
        if (variant == null || !Boolean.TRUE.equals(variant.getProduct().getActive()) || variant.getStock() <= 0) {
            return 0;
        }

        Optional<CartItem> existing = cartItemRepository.findByCartIdAndVariantId(cart.getId(), variant.getId());
        int inCart = existing.map(CartItem::getQuantity).orElse(0);
        int target = Math.min(Math.max(requested, inCart), variant.getStock());

        if (existing.isPresent()) {
            if (target > inCart) {
                existing.get().setQuantity(target);
                cartItemRepository.save(existing.get());
            }
        } else {
            CartItem newItem = new CartItem();
            newItem.setCart(cart);
            newItem.setVariant(variant);
            newItem.setQuantity(target);
            cartItemRepository.save(newItem);
        }
        return Math.min(target, requested);
    }

    private Cart createCart(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
        Cart cart = new Cart();
        cart.setUser(user);
        return cartRepository.save(cart);
    }

    private CartOutput toOutput(Cart cart) {
        List<CartItem> items = cartItemRepository.findByCartId(cart.getId());
        List<CartItemOutput> itemOutputs = items.stream()
                .map(item -> new CartItemOutput(
                        item.getId(),
                        item.getVariant().getId(),
                        item.getVariant().getProduct().getName(),
                        item.getVariant().getProduct().getImageUrl(),
                        item.getVariant().getSize(),
                        item.getVariant().getColor(),
                        item.getVariant().getPrice(),
                        item.getQuantity()
                ))
                .toList();
        return new CartOutput(cart.getId(), cart.getUser().getId(), itemOutputs, cart.getCreatedAt());
    }
}
