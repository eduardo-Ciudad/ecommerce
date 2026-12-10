package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.category.Category;
import com.eduardo.ecomerce.domain.category.CategoryRepository;
import com.eduardo.ecomerce.domain.product.Brand;
import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.product.ProductRepository;
import com.eduardo.ecomerce.domain.product.SearchTextNormalizer;
import com.eduardo.ecomerce.domain.product.SeasonalCollection;
import com.eduardo.ecomerce.domain.productimage.ProductImageRepository;
import com.eduardo.ecomerce.domain.productspecification.ProductSpecificationRepository;
import com.eduardo.ecomerce.domain.productvariant.SizeRange;
import com.eduardo.ecomerce.dto.input.product.ProductInput;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.product.ProductOutput;
import com.eduardo.ecomerce.dto.output.productimage.ProductImageOutput;
import com.eduardo.ecomerce.dto.output.productspecification.ProductSpecificationOutput;
import com.eduardo.ecomerce.dto.output.productvariant.ProductVariantOutput;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final StorageService storageService;
    private final ProductImageRepository productImageRepository;
    private final ProductSpecificationRepository productSpecificationRepository;

    @Transactional
    public ProductOutput create(ProductInput input) {
        Category category = categoryRepository.findById(input.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada"));
        Product product = new Product();
        product.setCategory(category);
        product.setName(input.name());
        product.setDescription(input.description());
        productRepository.save(product);
        log.info("Produto criado — id: {}, nome: {}", product.getId(), product.getName());
        return toOutput(product);
    }

    public PageResponse<ProductOutput> findAllActive(Pageable pageable, boolean includeWithoutImage, boolean includeOutOfStock, UUID categoryId, Brand brand, SizeRange sizeRange, SeasonalCollection collection, String nameQuery) {
        Set<UUID> categoryIds = categoryId == null ? null : resolveCategoryIdWithChildren(categoryId);
        List<String> brandValues = brand == null ? null : brand.getSpecificationValues();
        List<String> sizeValues = sizeRange == null ? null : sizeRange.getAcceptedSizes();
        // q: cada palavra (sem acento, singular) precisa aparecer no nome/categoria, ou o termo inteiro é SKU/GTIN exato
        String codeQuery = (nameQuery == null || nameQuery.isBlank()) ? null : nameQuery.trim().toLowerCase();
        List<String> tokens = codeQuery == null ? List.of() : SearchTextNormalizer.tokens(nameQuery);

        // "natal" na busca ativa a coleção; as outras palavras (ex.: "pijama") continuam filtrando o nome
        SeasonalCollection searchCollection = SeasonalCollection.fromTokens(tokens);
        if (searchCollection != null) {
            tokens = searchCollection.remainingTokens(tokens);
            // a query só filtra texto quando codeQuery não é nulo; sem palavras restantes, só a coleção vale
            codeQuery = tokens.isEmpty() ? null : String.join(" ", tokens);
            if (collection == null) {
                collection = searchCollection;
            }
        }

        List<String> namePatterns = tokens.isEmpty() ? null : tokens.stream()
                .map(token -> "%" + token + "%")
                .toList();

        Page<Product> page = productRepository.search(
                categoryIds, includeWithoutImage, brandValues, sizeValues, namePatterns, codeQuery,
                includeOutOfStock, collection, withStableSort(pageable));
        return PageResponse.from(page.map(this::toOutput));
    }

    // sem desempate único o Postgres devolve ordem diferente a cada página (DISTINCT + LIMIT/OFFSET),
    // repetindo uns produtos e escondendo outros no "carregar mais"
    private Pageable withStableSort(Pageable pageable) {
        Sort base = pageable.getSort().isSorted()
                ? pageable.getSort()
                : Sort.by(Sort.Order.desc("createdAt"));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), base.and(Sort.by(Sort.Order.asc("id"))));
    }

    public ProductOutput findByBlingProductId(Long blingProductId) {
        Product product = productRepository.findByBlingProductId(blingProductId)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado"));
        return toOutput(product);
    }

    private Set<UUID> resolveCategoryIdWithChildren(UUID categoryId) {
        Set<UUID> ids = new HashSet<>();
        ids.add(categoryId);
        categoryRepository.findByParentId(categoryId).forEach(child -> ids.add(child.getId()));
        return ids;
    }

    @Transactional(readOnly = true)
    public ProductOutput findById(UUID id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado"));
        return toOutput(product);
    }

    @Transactional
    public ProductOutput update(UUID id, ProductInput input) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado"));
        Category category = categoryRepository.findById(input.categoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada"));
        product.setCategory(category);
        product.setName(input.name());
        product.setDescription(input.description());
        productRepository.save(product);
        log.info("Produto atualizado — id: {}", id);
        return toOutput(product);
    }

    @Transactional
    public void delete(UUID id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado"));
        product.setActive(false);
        productRepository.save(product);
        log.info("Produto desativado (soft delete) — id: {}", id);
    }

    public String uploadImage(UUID productId, MultipartFile file) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new EntityNotFoundException("Produto não encontrado"));

        String oldImageUrl = product.getImageUrl();
        String imageUrl = storageService.upload(file, "products");
        product.setImageUrl(imageUrl);
        productRepository.save(product);

        if (oldImageUrl != null) {
            storageService.delete(oldImageUrl);
        }

        log.info("Imagem atualizada para o produto {}: {}", productId, imageUrl);
        return imageUrl;
    }

    private ProductOutput toOutput(Product product) {
        List<ProductVariantOutput> variants = product.getVariants().stream()
                .map(v -> new ProductVariantOutput(v.getId(), v.getSize(), v.getColor(), v.getGtin(), v.getSku(),
                        v.getPrice(), v.getStock(), v.getCreatedAt()))
                .toList();

        List<ProductImageOutput> images = productImageRepository
                .findByProductIdOrderByDisplayOrderAsc(product.getId()).stream()
                .map(img -> new ProductImageOutput(img.getId(), img.getUrl(), img.getThumbnailUrl(),
                        img.getColor(), img.getDisplayOrder(), img.getCreatedAt()))
                .toList();

        List<ProductSpecificationOutput> specifications = productSpecificationRepository
                .findByProductIdOrderByDisplayOrderAsc(product.getId()).stream()
                .map(spec -> new ProductSpecificationOutput(spec.getId(), spec.getName(), spec.getValue(), spec.getDisplayOrder(), spec.getCreatedAt()))
                .toList();

        return new ProductOutput(
                product.getId(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.getName(),
                product.getDescription(),
                product.getImageUrl(),
                images,
                specifications,
                product.getActive(),
                variants,
                product.getCreatedAt(),
                product.getBlingProductId()
        );
    }
}
