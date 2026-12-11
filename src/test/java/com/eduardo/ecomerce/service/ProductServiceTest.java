package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.category.Category;
import com.eduardo.ecomerce.domain.category.CategoryRepository;
import com.eduardo.ecomerce.domain.product.Brand;
import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.product.ProductRepository;
import com.eduardo.ecomerce.domain.product.SeasonalCollection;
import com.eduardo.ecomerce.domain.productimage.ProductImageRepository;
import com.eduardo.ecomerce.domain.productspecification.ProductSpecificationRepository;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.SizeRange;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.dto.input.product.ProductInput;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.product.ProductOutput;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private StorageService storageService;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductImageRepository productImageRepository;

    @Mock
    private ProductSpecificationRepository productSpecificationRepository;

    @Mock
    private ProductVariantRepository productVariantRepository;

    @InjectMocks
    private ProductService productService;

    private static final byte[] JPEG_BYTES = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};

    @Test
    void shouldCreateProductSuccessfully() {
        UUID categoryId = UUID.randomUUID();
        ProductInput input = new ProductInput(categoryId, "Vestido Rosa", "Vestido infantil");

        Category category = new Category();
        category.setId(categoryId);
        category.setName("Vestidos");

        Product saved = new Product();
        saved.setId(UUID.randomUUID());
        saved.setCategory(category);
        saved.setName(input.name());
        saved.setDescription(input.description());
        saved.setActive(true);
        saved.setCreatedAt(LocalDateTime.now());

        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category));
        when(productRepository.save(any(Product.class))).thenReturn(saved);

        ProductOutput output = productService.create(input);

        assertThat(output.name()).isEqualTo("Vestido Rosa");
        assertThat(output.categoryId()).isEqualTo(categoryId);
        assertThat(output.active()).isTrue();
    }

    @Test
    void shouldThrowWhenCategoryNotFound() {
        UUID categoryId = UUID.randomUUID();
        ProductInput input = new ProductInput(categoryId, "Vestido Rosa", null);

        when(categoryRepository.findById(categoryId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> productService.create(input));
    }

    @Test
    void shouldSoftDeleteProduct() {
        UUID productId = UUID.randomUUID();
        Product product = new Product();
        product.setId(productId);
        product.setActive(true);

        when(productRepository.findById(productId)).thenReturn(Optional.of(product));

        productService.delete(productId);

        assertThat(product.getActive()).isFalse();
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("Deve fazer upload de imagem e atualizar o produto")
    void uploadImageSuccess() {
        UUID productId = UUID.randomUUID();
        Product product = new Product();
        product.setId(productId);
        product.setName("Camiseta Infantil");

        var file = new MockMultipartFile(
                "file", "camiseta.jpg", "image/jpeg", JPEG_BYTES
        );

        when(productRepository.findById(productId)).thenReturn(Optional.of(product));
        when(storageService.upload(file, "products")).thenReturn("https://pub-test.r2.dev/products/abc.jpg");
        when(productRepository.save(any(Product.class))).thenReturn(product);

        String imageUrl = productService.uploadImage(productId, file);

        assertThat(imageUrl).isEqualTo("https://pub-test.r2.dev/products/abc.jpg");
        assertThat(product.getImageUrl()).isEqualTo("https://pub-test.r2.dev/products/abc.jpg");
        verify(productRepository).save(product);
    }

    @Test
    @DisplayName("Deve lançar exceção ao fazer upload para produto inexistente")
    void uploadImageProductNotFound() {
        UUID productId = UUID.randomUUID();
        var file = new MockMultipartFile(
                "file", "foto.jpg", "image/jpeg", JPEG_BYTES
        );

        when(productRepository.findById(productId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.uploadImage(productId, file))
                .isInstanceOf(EntityNotFoundException.class);

        verify(storageService, never()).upload(any(), anyString());
        verify(productRepository, never()).save(any());
    }

    @Test
    @DisplayName("findAllActive sem filtros deve chamar search com categoryIds, marca, tamanho e nome nulos")
    void findAllActiveWithoutFiltersCallsSearchWithNullFilters() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, false, false, null, null, null, null, null, null, null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com categoryId deve resolver categorias filhas e repassar para search")
    void findAllActiveWithCategoryResolvesChildrenAndPassesToSearch() {
        UUID categoryId = UUID.randomUUID();
        Pageable pageable = PageRequest.of(0, 20);
        when(categoryRepository.findByParentId(categoryId)).thenReturn(List.of());
        when(productRepository.search(any(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, false, false, categoryId, null, null, null, null, null, null);

        ArgumentCaptor<Collection<UUID>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(productRepository).search(captor.capture(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class));
        assertThat(captor.getValue()).containsExactly(categoryId);
    }

    @Test
    @DisplayName("findAllActive com marca deve repassar as grafias aceitas daquela marca para search")
    void findAllActiveWithBrandPassesSpecificationValuesToSearch() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(false), eq(Brand.FAKINI.getSpecificationValues()), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, false, false, null, Brand.FAKINI, null, null, null, null, null);

        verify(productRepository).search(isNull(), eq(false), eq(Brand.FAKINI.getSpecificationValues()), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com faixa de tamanho deve repassar os tamanhos aceitos para search")
    void findAllActiveWithSizeRangePassesAcceptedSizesToSearch() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(false), isNull(), eq(SizeRange.QUATRO_DEZ_ANOS.getAcceptedSizes()), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, false, false, null, null, SizeRange.QUATRO_DEZ_ANOS, null, null, null, null);

        verify(productRepository).search(isNull(), eq(false), isNull(), eq(SizeRange.QUATRO_DEZ_ANOS.getAcceptedSizes()), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com tamanhos específicos deve repassar a lista limpa para search")
    void findAllActiveWithSizesPassesTrimmedListToSearch() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(false), isNull(), eq(List.of("4", "6")), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, false, false, null, null, null, List.of(" 4 ", "", "6", "4"), null, null, null);

        verify(productRepository).search(isNull(), eq(false), isNull(), eq(List.of("4", "6")), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive só com tamanhos em branco não deve filtrar por tamanho")
    void findAllActiveWithBlankSizesDoesNotFilterBySize() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, false, false, null, null, null, List.of(" ", ""), null, null, null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com faixa e tamanhos deve repassar só a interseção")
    void findAllActiveWithSizeRangeAndSizesPassesIntersection() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(false), isNull(), eq(List.of("6")), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, false, false, null, null, SizeRange.QUATRO_DEZ_ANOS, List.of("2", "6"), null, null, null);

        verify(productRepository).search(isNull(), eq(false), isNull(), eq(List.of("6")), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com faixa e tamanhos sem interseção deve devolver página vazia sem consultar")
    void findAllActiveWithDisjointSizeRangeAndSizesReturnsEmptyPage() {
        Pageable pageable = PageRequest.of(0, 20);

        PageResponse<ProductOutput> result = productService.findAllActive(pageable, false, false, null, null, SizeRange.QUATRO_DEZ_ANOS, List.of("2"), null, null, null);

        assertThat(result.content()).isEmpty();
        verify(productRepository, never()).search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAvailableSizes deve devolver os tamanhos do repositório em ordem de grade")
    void findAvailableSizesReturnsSortedSizes() {
        when(productVariantRepository.findAvailableSizes()).thenReturn(List.of("10", "P bebê", "2", "G"));

        assertThat(productService.findAvailableSizes()).containsExactly("P bebê", "2", "10", "G");
    }

    @Test
    @DisplayName("findAllActive com nome em branco deve repassar null para search, não string vazia")
    void findAllActiveWithBlankNameQueryPassesNullToSearch() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, false, false, null, null, null, null, null, "   ", null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com q repassa o padrão de nome e o código exato (SKU/GTIN) normalizados")
    void findAllActiveWithQueryPassesNamePatternAndCodeQuery() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(true), isNull(), isNull(), eq(List.of("%sku%", "%1%")), eq("sku-1"), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, true, false, null, null, null, null, null, "  SKU-1 ", null);

        verify(productRepository).search(isNull(), eq(true), isNull(), isNull(), eq(List.of("%sku%", "%1%")), eq("sku-1"), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com código de barras repassa o GTIN como código exato")
    void findAllActiveWithGtinPassesCodeQuery() {
        Pageable pageable = PageRequest.of(0, 20);
        when(productRepository.search(isNull(), eq(true), isNull(), isNull(), eq(List.of("%7891234567895%")), eq("7891234567895"), eq(false), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(pageable, true, false, null, null, null, null, null, "7891234567895", null);

        verify(productRepository).search(isNull(), eq(true), isNull(), isNull(), eq(List.of("%7891234567895%")), eq("7891234567895"), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com q quebra em palavras normalizadas e mantém o termo inteiro como código")
    void findAllActiveWithQuerySplitsIntoNormalizedTokens() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, null, "Salopete Bebês de Poá", null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(),
                eq(List.of("%salopete%", "%bebe%", "%poa%")), eq("salopete bebês de poá"), eq(false), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive sem ordenação aplica createdAt DESC e desempate por id ASC")
    void findAllActiveWithoutSortAppliesCreatedAtDescAndIdAsc() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(2, 20), false, false, null, null, null, null, null, null, null);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), isNull(), isNull(), captor.capture());
        Pageable used = captor.getValue();
        assertThat(used.getPageNumber()).isEqualTo(2);
        assertThat(used.getPageSize()).isEqualTo(20);
        assertThat(used.getSort()).containsExactly(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("findAllActive com ordenação do cliente mantém a dele e acrescenta id ASC no fim")
    void findAllActiveWithClientSortKeepsItAndAppendsId() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20, Sort.by(Sort.Order.asc("name"))), false, false, null, null, null, null, null, null, null);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository).search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), isNull(), isNull(), captor.capture());
        assertThat(captor.getValue().getSort()).containsExactly(Sort.Order.asc("name"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("findAllActive repassa includeOutOfStock para search (admin enxerga esgotados)")
    void findAllActivePassesIncludeOutOfStockToSearch() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), true, true, null, null, null, null, null, null, null);

        verify(productRepository).search(isNull(), eq(true), isNull(), isNull(), isNull(), isNull(), eq(true), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com coleção Natal repassa a coleção e não filtra por texto")
    void findAllActiveWithCollectionPassesItWithoutText() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), any(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, SeasonalCollection.NATAL, null, null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false),
                eq(SeasonalCollection.NATAL), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com q=natal ativa a coleção sem exigir 'natal' no nome nem código")
    void findAllActiveWithNatalQueryActivatesCollection() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), any(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, null, " Natal ", null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false),
                eq(SeasonalCollection.NATAL), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com q=roupa de natal descarta palavras de enchimento")
    void findAllActiveWithFillerWordsKeepsOnlyCollection() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), any(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, null, "roupa de natal", null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false),
                eq(SeasonalCollection.NATAL), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com q=pijama de natal combina a coleção com o nome restante")
    void findAllActiveWithNatalAndOtherWordCombinesCollectionAndName() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), any(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, null, "Pijama de Natal", null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), eq(List.of("%pijama%")), eq("pijama"), eq(false),
                eq(SeasonalCollection.NATAL), isNull(), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com termo comum não ativa coleção")
    void findAllActiveWithRegularQueryKeepsCollectionNull() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), any(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, null, "vestido", null);

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), eq(List.of("%vestido%")), eq("vestido"), eq(false),
                isNull(), isNull(), any(Pageable.class));
    }

    @Test
    void findByIdReturnsVariantColorAndSize() {
        UUID productId = UUID.randomUUID();
        Category category = new Category();
        category.setId(UUID.randomUUID());

        Product product = new Product();
        product.setId(productId);
        product.setName("Short Moletinho");
        product.setCategory(category);
        product.setActive(true);

        ProductVariant variant = new ProductVariant();
        variant.setProduct(product);
        variant.setSize("4");
        variant.setColor("Rosa Neon");
        variant.setSku("SHORT-ROSA-4");
        variant.setPrice(new java.math.BigDecimal("34.99"));
        variant.setStock(2);
        product.getVariants().add(variant);

        when(productRepository.findById(productId)).thenReturn(Optional.of(product));

        ProductOutput output = productService.findById(productId);

        assertThat(output.variants()).hasSize(1);
        assertThat(output.variants().get(0).size()).isEqualTo("4");
        assertThat(output.variants().get(0).color()).isEqualTo("Rosa Neon");
        assertThat(output.variants().get(0).sku()).isEqualTo("SHORT-ROSA-4");
    }

    @Test
    @DisplayName("findAllActive repassa maxPrice para search")
    void findAllActivePassesMaxPriceToSearch() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), any(), any(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, null, null, new BigDecimal("49.90"));

        verify(productRepository).search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(),
                eq(new BigDecimal("49.90")), any(Pageable.class));
    }

    @Test
    @DisplayName("findAllActive com maxPrice zero ou negativo não filtra por preço")
    void findAllActiveWithZeroOrNegativeMaxPriceDoesNotFilter() {
        when(productRepository.search(any(), anyBoolean(), any(), any(), any(), any(), anyBoolean(), any(), any(), any(Pageable.class)))
                .thenReturn(Page.empty());

        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, null, null, BigDecimal.ZERO);
        productService.findAllActive(PageRequest.of(0, 20), false, false, null, null, null, null, null, null, new BigDecimal("-1"));

        verify(productRepository, times(2)).search(isNull(), eq(false), isNull(), isNull(), isNull(), isNull(), eq(false), isNull(),
                isNull(), any(Pageable.class));
    }
}
