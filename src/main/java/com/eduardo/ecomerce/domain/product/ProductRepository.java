package com.eduardo.ecomerce.domain.product;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {


    boolean existsByCategoryId(UUID categoryId);
    Optional<Product> findByBlingProductId(Long blingProductId);

    // ---------- Dashboard do admin ----------

    long countByActive(boolean active);

    @Query("SELECT COUNT(p) FROM Product p WHERE p.active = true AND (p.imageUrl IS NULL OR p.imageUrl = '')")
    long countActiveWithoutImage();

    @Modifying
    @Query("UPDATE Product p SET p.active = false WHERE p.blingProductId IS NOT NULL AND p.active = true AND p.blingProductId NOT IN :seenIds")
    int deactivateMissingFromBling(@Param("seenIds") Collection<Long> seenIds);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Product p SET p.minPrice = (SELECT MIN(v.price) FROM ProductVariant v WHERE v.product = p AND v.price > 0)")
    int refreshAllMinPrices();

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Product p SET p.minPrice = (SELECT MIN(v.price) FROM ProductVariant v WHERE v.product = p AND v.price > 0) WHERE p.id = :productId")
    int refreshMinPrice(@Param("productId") UUID productId);

    @Query("""
    SELECT DISTINCT p FROM Product p
    WHERE p.active = true
      AND (:categoryIds IS NULL OR p.category.id IN :categoryIds)
      AND (:includeWithoutImage = true OR (p.imageUrl IS NOT NULL AND p.imageUrl <> ''))
      AND (:brandValues IS NULL OR EXISTS (
          SELECT 1 FROM ProductSpecification ps
          WHERE ps.product = p AND ps.name = 'Marca' AND ps.value IN :brandValues
      ))
      AND (:sizeValues IS NULL OR EXISTS (
          SELECT 1 FROM ProductVariant pv
          WHERE pv.product = p AND pv.size IN :sizeValues
            AND (:includeOutOfStock = true OR pv.stock > 0)
      ))
      AND (:codeQuery IS NULL
           OR ((:t1 IS NULL OR p.searchText LIKE :t1)
               AND (:t2 IS NULL OR p.searchText LIKE :t2)
               AND (:t3 IS NULL OR p.searchText LIKE :t3)
               AND (:t4 IS NULL OR p.searchText LIKE :t4)
               AND (:t5 IS NULL OR p.searchText LIKE :t5))
           OR EXISTS (
               SELECT 1 FROM ProductVariant pv2
               WHERE pv2.product = p
                 AND (LOWER(pv2.sku) = :codeQuery OR pv2.gtin = :codeQuery)
           ))
      AND (:includeOutOfStock = true OR EXISTS (
          SELECT 1 FROM ProductVariant pv3
          WHERE pv3.product = p AND pv3.stock > 0
      ))
      AND (:collectionActive = false
           OR EXISTS (
               SELECT 1 FROM ProductVariant pv4
               WHERE pv4.product = p
                 AND (:includeOutOfStock = true OR pv4.stock > 0)
                 AND ((:c1 IS NOT NULL AND LOWER(pv4.color) LIKE :c1)
                      OR (:c2 IS NOT NULL AND LOWER(pv4.color) LIKE :c2)
                      OR (:c3 IS NOT NULL AND LOWER(pv4.color) LIKE :c3))
           )
           OR (:n1 IS NOT NULL AND p.searchText LIKE :n1)
           OR (:n2 IS NOT NULL AND p.searchText LIKE :n2)
           OR (:n3 IS NOT NULL AND p.searchText LIKE :n3))
      AND (:maxPrice IS NULL OR p.minPrice <= :maxPrice)
    """)
    Page<Product> searchByTokens(
            @Param("categoryIds") Collection<UUID> categoryIds,
            @Param("includeWithoutImage") boolean includeWithoutImage,
            @Param("brandValues") Collection<String> brandValues,
            @Param("sizeValues") Collection<String> sizeValues,
            @Param("t1") String t1,
            @Param("t2") String t2,
            @Param("t3") String t3,
            @Param("t4") String t4,
            @Param("t5") String t5,
            @Param("codeQuery") String codeQuery,
            @Param("includeOutOfStock") boolean includeOutOfStock,
            @Param("collectionActive") boolean collectionActive,
            @Param("c1") String c1,
            @Param("c2") String c2,
            @Param("c3") String c3,
            @Param("n1") String n1,
            @Param("n2") String n2,
            @Param("n3") String n3,
            @Param("maxPrice") BigDecimal maxPrice,
            Pageable pageable
    );

    /**
     * namePatterns: até 5 padrões "%palavra%" (já normalizados); cada um precisa bater no search_text.
     * codeQuery: termo inteiro em minúsculas, para SKU/GTIN exato. Ambos nulos = sem busca por texto.
     * collection: coleção sazonal (cor da variante com estoque OU palavra no nome); null = sem filtro.
     */
    default Page<Product> search(
            Collection<UUID> categoryIds,
            boolean includeWithoutImage,
            Collection<String> brandValues,
            Collection<String> sizeValues,
            List<String> namePatterns,
            String codeQuery,
            boolean includeOutOfStock,
            SeasonalCollection collection,
            BigDecimal maxPrice,
            Pageable pageable
    ) {
        List<String> patterns = namePatterns == null ? List.of() : namePatterns;
        List<String> colors = collection == null ? List.of() : collection.getColorPatterns();
        List<String> names = collection == null ? List.of() : collection.getNamePatterns();
        return searchByTokens(categoryIds, includeWithoutImage, brandValues, sizeValues,
                patternAt(patterns, 0), patternAt(patterns, 1), patternAt(patterns, 2),
                patternAt(patterns, 3), patternAt(patterns, 4),
                codeQuery, includeOutOfStock,
                collection != null,
                patternAt(colors, 0), patternAt(colors, 1), patternAt(colors, 2),
                patternAt(names, 0), patternAt(names, 1), patternAt(names, 2),
                maxPrice,
                pageable);
    }

    private static String patternAt(List<String> patterns, int index) {
        return index < patterns.size() ? patterns.get(index) : null;
    }

}
