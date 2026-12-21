package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.domain.outfit.CategoryComplementRepository;
import com.eduardo.ecomerce.domain.outfit.ColorClassifier;
import com.eduardo.ecomerce.domain.outfit.ColorProfile;
import com.eduardo.ecomerce.domain.outfit.MatchReason;
import com.eduardo.ecomerce.domain.outfit.OutfitMatcher;
import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.product.ProductRepository;
import com.eduardo.ecomerce.domain.productspecification.ProductSpecificationRepository;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.dto.output.product.ProductComplementOutput;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Escolhe a peça do "Comprar junto": categoria complementar + cor que combina com a escolhida pelo cliente. */
@Service
@RequiredArgsConstructor
public class ProductComplementService {

    private final ProductRepository productRepository;
    private final CategoryComplementRepository categoryComplementRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductSpecificationRepository productSpecificationRepository;
    private final ProductService productService;

    @Transactional(readOnly = true)
    public Optional<ProductComplementOutput> findComplement(UUID productId, String color, String size) {
        Product product = productRepository.findById(productId)
                .filter(p -> Boolean.TRUE.equals(p.getActive()))
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado"));
        if (product.getCategory() == null) {
            return Optional.empty();
        }

        List<UUID> complementCategoryIds = categoryComplementRepository.findComplementCategoryIds(product.getCategory().getId());
        if (complementCategoryIds.isEmpty()) {
            return Optional.empty();
        }

        List<ProductVariant> candidates = productVariantRepository.findComplementCandidates(complementCategoryIds, productId);
        if (candidates.isEmpty()) {
            return Optional.empty();
        }

        ColorProfile viewed = ColorClassifier.classify(hasText(color) ? color : firstColorInStock(product));
        Map<UUID, String> brands = brandsOf(product, candidates);
        String viewedBrand = brands.get(productId);

        Map<UUID, List<ProductVariant>> byProduct = new LinkedHashMap<>();
        for (ProductVariant variant : candidates) {
            byProduct.computeIfAbsent(variant.getProduct().getId(), id -> new ArrayList<>()).add(variant);
        }

        List<Choice> choices = new ArrayList<>();
        for (List<ProductVariant> variants : byProduct.values()) {
            Product candidate = variants.get(0).getProduct();
            boolean sameBrand = viewedBrand != null && viewedBrand.equals(brands.get(candidate.getId()));
            bestChoice(candidate, variants, viewed, sameBrand, size).ifPresent(choices::add);
        }

        return choices.stream()
                .min(Choice.BEST_FIRST)
                .map(best -> new ProductComplementOutput(
                        productService.findById(best.product().getId()),
                        best.color(),
                        best.sizeAvailable() ? size : null,
                        MatchReason.fromScore(best.score())));
    }

    /** Melhor cor do produto candidato; vazio se nenhuma combina. */
    private static Optional<Choice> bestChoice(Product candidate, List<ProductVariant> variants, ColorProfile viewed,
                                               boolean sameBrand, String size) {
        Map<String, List<ProductVariant>> byColor = new LinkedHashMap<>();
        for (ProductVariant variant : variants) {
            if (hasText(variant.getColor())) {
                byColor.computeIfAbsent(variant.getColor().trim(), c -> new ArrayList<>()).add(variant);
            }
        }

        Choice best = null;
        for (Map.Entry<String, List<ProductVariant>> entry : byColor.entrySet()) {
            int score = OutfitMatcher.score(viewed, ColorClassifier.classify(entry.getKey()), sameBrand);
            if (score == OutfitMatcher.NO_MATCH) {
                continue;
            }
            boolean sizeAvailable = hasText(size) && entry.getValue().stream()
                    .anyMatch(v -> v.getSize() != null && v.getSize().trim().equalsIgnoreCase(size.trim()));
            Choice choice = new Choice(candidate, entry.getKey(), score, sizeAvailable);
            if (best == null || Choice.BEST_FIRST.compare(choice, best) < 0) {
                best = choice;
            }
        }
        return Optional.ofNullable(best);
    }

    private Map<UUID, String> brandsOf(Product viewed, List<ProductVariant> candidates) {
        Set<UUID> ids = new HashSet<>();
        ids.add(viewed.getId());
        candidates.forEach(v -> ids.add(v.getProduct().getId()));

        Map<UUID, String> brands = new HashMap<>();
        productSpecificationRepository.findBrandsByProductIds(ids)
                .forEach(b -> brands.putIfAbsent(b.getProductId(), b.getValue().trim().toLowerCase(Locale.ROOT)));
        return brands;
    }

    private static String firstColorInStock(Product product) {
        if (product.getVariants() == null) {
            return null;
        }
        return product.getVariants().stream()
                .filter(v -> v.getStock() != null && v.getStock() > 0 && hasText(v.getColor()))
                .map(ProductVariant::getColor)
                .findFirst()
                .orElse(null);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private record Choice(Product product, String color, int score, boolean sizeAvailable) {

        /** Maior pontuação, depois quem tem o tamanho pedido, depois o produto mais recente. */
        static final Comparator<Choice> BEST_FIRST = Comparator
                .comparingInt(Choice::score).reversed()
                .thenComparing(Choice::sizeAvailable, Comparator.reverseOrder())
                .thenComparing(c -> c.product().getCreatedAt(), Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder()))
                .thenComparing(c -> c.product().getId().toString());
    }
}
