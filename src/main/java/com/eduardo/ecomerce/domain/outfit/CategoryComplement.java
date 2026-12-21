package com.eduardo.ecomerce.domain.outfit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** Par de categorias do "Comprar junto": quem vê category_id recebe sugestão de complement_category_id. */
@Entity
@Table(name = "category_complements")
@IdClass(CategoryComplementId.class)
@Getter
@Setter
@NoArgsConstructor
public class CategoryComplement {

    @Id
    @Column(name = "category_id")
    private UUID categoryId;

    @Id
    @Column(name = "complement_category_id")
    private UUID complementCategoryId;

    @Column(name = "display_order", nullable = false)
    private Integer displayOrder = 0;
}
