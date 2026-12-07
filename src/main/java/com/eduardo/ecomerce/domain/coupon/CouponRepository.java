package com.eduardo.ecomerce.domain.coupon;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CouponRepository extends JpaRepository<Coupon, UUID> {

    Optional<Coupon> findByCode(String code);

    Optional<Coupon> findByCodeAndActiveTrue(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Coupon c WHERE c.code = :code AND c.active = true")
    Optional<Coupon> findActiveByCodeForUpdate(@Param("code") String code);

    /** Cupons que podem aparecer em "Cupons disponíveis": públicos marcados como listed ou pessoais do cliente. */
    @Query("""
            SELECT c FROM Coupon c
            LEFT JOIN c.user u
            WHERE c.active = true
              AND ((c.listed = true AND u IS NULL) OR u.id = :userId)
            ORDER BY c.discountPercent DESC, c.createdAt DESC
            """)
    List<Coupon> findAvailableCandidates(@Param("userId") UUID userId);

    @Query("""
            SELECT c FROM Coupon c
            WHERE c.active = true
              AND c.listed = true
              AND c.firstPurchaseOnly = true
              AND c.user IS NULL
            ORDER BY c.discountPercent DESC, c.createdAt DESC
            """)
    List<Coupon> findHighlightCandidates();

    @Query("""
            SELECT o.coupon.id AS couponId, COUNT(o) AS uses
            FROM Order o
            WHERE o.coupon.id IN :couponIds
              AND o.status <> com.eduardo.ecomerce.domain.order.OrderStatus.CANCELLED
            GROUP BY o.coupon.id
            """)
    List<CouponUsage> countUsesByCouponIds(@Param("couponIds") Collection<UUID> couponIds);

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, UUID id);

    Page<Coupon> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
