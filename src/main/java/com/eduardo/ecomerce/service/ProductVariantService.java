package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.product.ProductRepository;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.dto.input.productvariant.ProductVariantInput;
import com.eduardo.ecomerce.dto.output.productvariant.ProductVariantOutput;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductVariantService {

    private final ProductVariantRepository productVariantRepository;
    private final ProductRepository productRepository;

    @Transactional
    public ProductVariantOutput create(UUID productId, ProductVariantInput input) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado"));
        ProductVariant variant = new ProductVariant();
        variant.setProduct(product);
        variant.setSize(input.size());
        variant.setColor(normalizeColor(input.color()));
        variant.setPrice(input.price());
        variant.setStock(input.stock());
        productVariantRepository.save(variant);
        refreshMinPriceOf(product);
        log.info("Variante criada — produtoId: {}, tamanho: {}", productId, input.size());
        return toOutput(variant);
    }

    @Transactional
    public ProductVariantOutput update(UUID id, ProductVariantInput input) {
        ProductVariant variant = productVariantRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Variante não encontrada"));
        variant.setSize(input.size());
        if (input.color() != null) {
            variant.setColor(normalizeColor(input.color()));
        }
        variant.setPrice(input.price());
        variant.setStock(input.stock());
        productVariantRepository.save(variant);
        refreshMinPriceOf(variant.getProduct());
        log.info("Variante atualizada — id: {}", id);
        return toOutput(variant);
    }

    @Transactional
    public void delete(UUID id) {
        ProductVariant variant = productVariantRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Variante não encontrada"));
        Product product = variant.getProduct();
        productVariantRepository.deleteById(id);
        refreshMinPriceOf(product);
        log.info("Variante removida — id: {}", id);
    }

    private void refreshMinPriceOf(Product product) {
        if (product != null && product.getId() != null) {
            productRepository.refreshMinPrice(product.getId());
        }
    }

    private String normalizeColor(String color) {
        if (color == null || color.isBlank()) {
            return null;
        }
        return color.trim();
    }

    private ProductVariantOutput toOutput(ProductVariant variant) {
        return new ProductVariantOutput(
                variant.getId(),
                variant.getSize(),
                variant.getColor(),
                variant.getGtin(),
                variant.getSku(),
                variant.getPrice(),
                variant.getStock(),
                variant.getCreatedAt()
        );
    }
}
