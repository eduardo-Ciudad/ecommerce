package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.category.Category;
import com.eduardo.ecomerce.domain.outfit.CategoryComplementRepository;
import com.eduardo.ecomerce.domain.outfit.MatchReason;
import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.product.ProductRepository;
import com.eduardo.ecomerce.domain.productspecification.ProductSpecificationRepository;
import com.eduardo.ecomerce.domain.productspecification.ProductSpecificationRepository.FeedBrandView;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.dto.output.product.ProductComplementOutput;
import com.eduardo.ecomerce.dto.output.product.ProductOutput;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductComplementServiceTest {

    @Mock private ProductRepository productRepository;
    @Mock private CategoryComplementRepository categoryComplementRepository;
    @Mock private ProductVariantRepository productVariantRepository;
    @Mock private ProductSpecificationRepository productSpecificationRepository;
    @Mock private ProductService productService;

    private ProductComplementService service;
    private Category shorts;
    private Category camisetas;
    private Product shortAmarelo;
    private final List<FeedBrandView> brands = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new ProductComplementService(productRepository, categoryComplementRepository,
                productVariantRepository, productSpecificationRepository, productService);

        shorts = category();
        camisetas = category();
        shortAmarelo = product(shorts, LocalDateTime.of(2026, 12, 1, 10, 0));
        shortAmarelo.getVariants().add(variant(shortAmarelo, "Amarelo", "6", 3));

        lenient().when(productRepository.findById(shortAmarelo.getId())).thenReturn(Optional.of(shortAmarelo));
        lenient().when(categoryComplementRepository.findComplementCategoryIds(shorts.getId())).thenReturn(List.of(camisetas.getId()));
        lenient().when(productSpecificationRepository.findBrandsByProductIds(anyCollection())).thenReturn(brands);
        lenient().when(productService.findById(any(UUID.class))).thenAnswer(inv -> mock(ProductOutput.class));
    }

    private static Category category() {
        Category category = new Category();
        category.setId(UUID.randomUUID());
        return category;
    }

    private static Product product(Category category, LocalDateTime createdAt) {
        Product product = new Product();
        product.setId(UUID.randomUUID());
        product.setCategory(category);
        product.setActive(true);
        product.setCreatedAt(createdAt);
        return product;
    }

    private static ProductVariant variant(Product product, String color, String size, int stock) {
        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setProduct(product);
        variant.setColor(color);
        variant.setSize(size);
        variant.setStock(stock);
        return variant;
    }

    private void brand(Product product, String value) {
        UUID id = product.getId();
        brands.add(new FeedBrandView() {
            public UUID getProductId() { return id; }
            public String getValue() { return value; }
        });
    }

    private void candidates(ProductVariant... variants) {
        when(productVariantRepository.findComplementCandidates(List.of(camisetas.getId()), shortAmarelo.getId()))
                .thenReturn(List.of(variants));
    }

    @Test
    void produtoInexistente_404() {
        UUID id = UUID.randomUUID();
        when(productRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findComplement(id, null, null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void produtoInativo_404() {
        shortAmarelo.setActive(false);

        assertThatThrownBy(() -> service.findComplement(shortAmarelo.getId(), null, null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void categoriaSemComplemento_devolveVazioSemBuscarCandidatas() {
        when(categoryComplementRepository.findComplementCategoryIds(shorts.getId())).thenReturn(List.of());

        assertThat(service.findComplement(shortAmarelo.getId(), "Amarelo", "6")).isEmpty();
        verify(productVariantRepository, never()).findComplementCandidates(anyCollection(), any());
    }

    @Test
    void buscaCandidatasExcluindoOProdutoVisto() {
        candidates();

        service.findComplement(shortAmarelo.getId(), "Amarelo", "6");

        verify(productVariantRepository).findComplementCandidates(List.of(camisetas.getId()), shortAmarelo.getId());
    }

    @Test
    void nenhumaCandidataCombina_devolveVazio() {
        Product camisetaPink = product(camisetas, LocalDateTime.now());
        candidates(variant(camisetaPink, "pink", "6", 2), variant(camisetaPink, "branco gatinha", "6", 1));
        shortAmarelo.getVariants().clear();
        shortAmarelo.getVariants().add(variant(shortAmarelo, "amarelo panda", "6", 3));

        assertThat(service.findComplement(shortAmarelo.getId(), "amarelo panda", "6")).isEmpty();
    }

    @Test
    void neutraGanhaDeColoridaCompativel_eEscolheACorNeutraDoProduto() {
        Product camisetaRosa = product(camisetas, LocalDateTime.of(2026, 12, 20, 0, 0));
        Product camisetaBasica = product(camisetas, LocalDateTime.of(2026, 11, 1, 0, 0));
        candidates(
                variant(camisetaRosa, "rosa", "6", 5),
                variant(camisetaBasica, "pink", "6", 5),
                variant(camisetaBasica, "Off White", "6", 2));

        ProductComplementOutput out = service.findComplement(shortAmarelo.getId(), "Amarelo", "6").orElseThrow();

        verify(productService).findById(camisetaBasica.getId());
        assertThat(out.suggestedColor()).isEqualTo("Off White");
        assertThat(out.reason()).isEqualTo(MatchReason.NEUTRAL);
    }

    @Test
    void mesmaMarcaComCorEmComum_ganhaDeNeutra() {
        Product camisetaNeutra = product(camisetas, LocalDateTime.now());
        Product camisetaDoConjunto = product(camisetas, LocalDateTime.of(2025, 1, 1, 0, 0));
        candidates(
                variant(camisetaNeutra, "branco", "6", 5),
                variant(camisetaDoConjunto, "amarelo", "6", 5));
        brand(shortAmarelo, "Brandili");
        brand(camisetaDoConjunto, " brandili ");
        brand(camisetaNeutra, "Malwee Kids");

        ProductComplementOutput out = service.findComplement(shortAmarelo.getId(), "Amarelo", "6").orElseThrow();

        verify(productService).findById(camisetaDoConjunto.getId());
        assertThat(out.reason()).isEqualTo(MatchReason.SAME_BRAND);
        assertThat(out.suggestedColor()).isEqualTo("amarelo");
    }

    @Test
    void tamanhoComEstoqueNaCorSugerida_vemPreenchido() {
        Product camiseta = product(camisetas, LocalDateTime.now());
        candidates(variant(camiseta, "cinza", "6", 1), variant(camiseta, "cinza", "8", 1));

        ProductComplementOutput out = service.findComplement(shortAmarelo.getId(), "Amarelo", "6").orElseThrow();

        assertThat(out.suggestedSize()).isEqualTo("6");
    }

    @Test
    void tamanhoSemEstoqueNaCorSugerida_vemNull() {
        Product camiseta = product(camisetas, LocalDateTime.now());
        candidates(variant(camiseta, "cinza", "8", 1));

        ProductComplementOutput out = service.findComplement(shortAmarelo.getId(), "Amarelo", "6").orElseThrow();

        assertThat(out.suggestedColor()).isEqualTo("cinza");
        assertThat(out.suggestedSize()).isNull();
    }

    @Test
    void empate_preferePecaQueTemOTamanhoPedido() {
        Product semTamanho = product(camisetas, LocalDateTime.of(2026, 12, 20, 0, 0));
        Product comTamanho = product(camisetas, LocalDateTime.of(2026, 1, 1, 0, 0));
        candidates(variant(semTamanho, "branco", "10", 1), variant(comTamanho, "preto", "6", 1));

        service.findComplement(shortAmarelo.getId(), "Amarelo", "6");

        verify(productService).findById(comTamanho.getId());
    }

    @Test
    void semCorNaRequisicao_usaACorDaPrimeiraVarianteComEstoque() {
        shortAmarelo.getVariants().clear();
        shortAmarelo.getVariants().add(variant(shortAmarelo, "pink", "6", 0));
        shortAmarelo.getVariants().add(variant(shortAmarelo, "Amarelo", "6", 2));
        Product camisetaPink = product(camisetas, LocalDateTime.now());
        candidates(variant(camisetaPink, "pink", "6", 2));

        assertThat(service.findComplement(shortAmarelo.getId(), null, "6")).isEmpty();
        verify(productService, never()).findById(eq(camisetaPink.getId()));
    }
}
