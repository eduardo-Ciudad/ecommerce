package com.eduardo.ecomerce.domain.outfit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface CategoryComplementRepository extends JpaRepository<CategoryComplement, CategoryComplementId> {

    @Query("""
            SELECT cc.complementCategoryId FROM CategoryComplement cc
            WHERE cc.categoryId = :categoryId
            ORDER BY cc.displayOrder ASC
            """)
    List<UUID> findComplementCategoryIds(@Param("categoryId") UUID categoryId);
}
