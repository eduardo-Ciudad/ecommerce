package com.eduardo.ecomerce.domain.outfit;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class CategoryComplementId implements Serializable {

    private UUID categoryId;
    private UUID complementCategoryId;
}
