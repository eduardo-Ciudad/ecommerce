package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.product.ProductRepository;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.dto.input.productvariant.ProductVariantInput;
import com.eduardo.ecomerce.dto.output.productvariant.ProductVariantOutput;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductVariantServiceTest {

    @Mock
    private ProductVariantRepository productVariantRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductVariantService productVariantService;

    @Test
    void shouldCreateVariantSuccessfully() {
        UUID productId = UUID.randomUUID();
        ProductVariantInput input = new ProductVariantInput("P", null, new BigDecimal("29.90"), 10);

        Product product = new Product();
        product.setId(productId);
        product.setName("Vestido Rosa");

        ProductVariant saved = new ProductVariant();
        saved.setId(UUID.randomUUID());
        saved.setProduct(product);
        saved.setSize("P");
        saved.setPrice(new BigDecimal("29.90"));
        saved.setStock(10);
        saved.setCreatedAt(LocalDateTime.now());

        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(productVariantRepository.save(any(ProductVariant.class))).thenReturn(saved);

        ProductVariantOutput output = productVariantService.create(productId, input);

        assertThat(output.size()).isEqualTo("P");
        assertThat(output.price()).isEqualByComparingTo(new BigDecimal("29.90"));
        assertThat(output.stock()).isEqualTo(10);
    }

    @Test
    void shouldThrowWhenProductNotFound() {
        UUID productId = UUID.randomUUID();
        ProductVariantInput input = new ProductVariantInput("M", null, new BigDecimal("35.00"), 5);

        when(productRepository.findById(productId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> productVariantService.create(productId, input));
    }

    @Test
    void createTrimsColorFromInput() {
        UUID productId = UUID.randomUUID();
        Product product = new Product();
        product.setId(productId);
        ProductVariantInput input = new ProductVariantInput("4", "  Rosa Neon ", new BigDecimal("34.99"), 2);

        when(productRepository.findById(productId)).thenReturn(Optional.of(product));

        ProductVariantOutput output = productVariantService.create(productId, input);

        assertThat(output.color()).isEqualTo("Rosa Neon");
    }

    @Test
    void updateReturnsSkuAndGtinOfExistingVariant() {
        UUID variantId = UUID.randomUUID();
        ProductVariant existing = new ProductVariant();
        existing.setId(variantId);
        existing.setSku("VR-P");
        existing.setGtin("7891234567895");
        ProductVariantInput input = new ProductVariantInput("P", null, new BigDecimal("29.90"), 3);

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(existing));

        ProductVariantOutput output = productVariantService.update(variantId, input);

        assertThat(output.sku()).isEqualTo("VR-P");
        assertThat(output.gtin()).isEqualTo("7891234567895");
    }

    @Test
    void updateKeepsExistingColorWhenInputColorIsNull() {
        UUID variantId = UUID.randomUUID();
        ProductVariant existing = new ProductVariant();
        existing.setId(variantId);
        existing.setColor("Preto");
        ProductVariantInput input = new ProductVariantInput("6", null, new BigDecimal("39.90"), 7);

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(existing));

        ProductVariantOutput output = productVariantService.update(variantId, input);

        assertThat(output.color()).isEqualTo("Preto");
        assertThat(output.stock()).isEqualTo(7);
    }

    @Test
    void updateClearsColorWhenInputColorIsBlank() {
        UUID variantId = UUID.randomUUID();
        ProductVariant existing = new ProductVariant();
        existing.setId(variantId);
        existing.setColor("Preto");
        ProductVariantInput input = new ProductVariantInput("6", "   ", new BigDecimal("39.90"), 7);

        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(existing));

        ProductVariantOutput output = productVariantService.update(variantId, input);

        assertThat(output.color()).isNull();
    }

    @Test
    void createRefreshesMinPriceOfProduct() {
        UUID productId = UUID.randomUUID();
        Product product = new Product();
        product.setId(productId);
        when(productRepository.findById(productId)).thenReturn(Optional.of(product));

        productVariantService.create(productId, new ProductVariantInput("P", null, new BigDecimal("29.90"), 10));

        verify(productRepository).refreshMinPrice(productId);
    }

    @Test
    void updateRefreshesMinPriceOfVariantProduct() {
        UUID productId = UUID.randomUUID();
        Product product = new Product();
        product.setId(productId);
        UUID variantId = UUID.randomUUID();
        ProductVariant existing = new ProductVariant();
        existing.setId(variantId);
        existing.setProduct(product);
        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(existing));

        productVariantService.update(variantId, new ProductVariantInput("6", null, new BigDecimal("39.90"), 7));

        verify(productRepository).refreshMinPrice(productId);
    }

    @Test
    void deleteRefreshesMinPriceOfDeletedVariantProduct() {
        UUID productId = UUID.randomUUID();
        Product product = new Product();
        product.setId(productId);
        UUID variantId = UUID.randomUUID();
        ProductVariant existing = new ProductVariant();
        existing.setId(variantId);
        existing.setProduct(product);
        when(productVariantRepository.findById(variantId)).thenReturn(Optional.of(existing));

        productVariantService.delete(variantId);

        verify(productVariantRepository).deleteById(variantId);
        verify(productRepository).refreshMinPrice(productId);
    }

    @Test
    void deleteMissingVariantThrowsAndDoesNotRefresh() {
        UUID variantId = UUID.randomUUID();
        when(productVariantRepository.findById(variantId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> productVariantService.delete(variantId));

        verify(productVariantRepository, never()).deleteById(any());
        verify(productRepository, never()).refreshMinPrice(any());
    }
}
