package com.eduardo.ecomerce.domain.productvariant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, UUID> {

    Optional<ProductVariant> findByBlingVariationId(Long blingVariationId);
    Optional<ProductVariant> findBySku(String sku);

    @Query("""
            SELECT DISTINCT v.size FROM ProductVariant v
            WHERE v.product.active = true
              AND v.stock > 0
              AND v.size IS NOT NULL AND v.size <> ''
              AND v.product.imageUrl IS NOT NULL AND v.product.imageUrl <> ''
            """)
    List<String> findAvailableSizes();

    @Modifying
    @Query("""
            UPDATE ProductVariant v SET v.stock = 0
            WHERE v.product.id = :productId
              AND v.stock > 0
              AND (v.blingVariationId IS NULL OR v.blingVariationId NOT IN :listedIds)
            """)
    int zeroStockOfVariantsMissingFromBling(@Param("productId") UUID productId,
                                            @Param("listedIds") Collection<Long> listedIds);

    @Query("""
            SELECT v FROM ProductVariant v
            JOIN FETCH v.product p
            JOIN FETCH p.category c
            LEFT JOIN FETCH c.parent
            WHERE p.active = true
            ORDER BY p.id, v.id
            """)
    List<ProductVariant> findAllForFeed();

    /** Variantes com estoque que podem ser sugeridas no "Comprar junto". */
    @Query("""
            SELECT v FROM ProductVariant v
            JOIN FETCH v.product p
            WHERE p.active = true
              AND p.category.id IN :categoryIds
              AND p.id <> :excludedProductId
              AND v.stock > 0
              AND p.imageUrl IS NOT NULL AND p.imageUrl <> ''
            """)
    List<ProductVariant> findComplementCandidates(@Param("categoryIds") Collection<UUID> categoryIds,
                                                  @Param("excludedProductId") UUID excludedProductId);

    // ---------- Dashboard do admin (só variantes de produto ativo, as que aparecem na loja) ----------

    @Query("SELECT COUNT(v) FROM ProductVariant v WHERE v.product.active = true")
    long countOfActiveProducts();

    @Query("SELECT COUNT(v) FROM ProductVariant v WHERE v.product.active = true AND v.stock <= 0")
    long countOutOfStockOfActiveProducts();

    @Query("SELECT COUNT(v) FROM ProductVariant v WHERE v.product.active = true AND (v.gtin IS NULL OR v.gtin = '')")
    long countWithoutGtinOfActiveProducts();

}
