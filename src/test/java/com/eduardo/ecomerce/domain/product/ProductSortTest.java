package com.eduardo.ecomerce.domain.product;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

class ProductSortTest {

    @Test
    @DisplayName("sem ordenação usa createdAt desc e desempata por id")
    void unsortedUsesDefault() {
        Sort sort = ProductSort.resolve(Sort.unsorted());

        assertThat(sort).containsExactly(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("price,asc vira minPrice asc")
    void priceAscMapsToMinPrice() {
        Sort sort = ProductSort.resolve(Sort.by(Sort.Order.asc("price")));

        assertThat(sort).containsExactly(Sort.Order.asc("minPrice"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("price,desc vira minPrice desc")
    void priceDescMapsToMinPrice() {
        Sort sort = ProductSort.resolve(Sort.by(Sort.Order.desc("price")));

        assertThat(sort).containsExactly(Sort.Order.desc("minPrice"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("createdAt mantém a direção pedida")
    void createdAtKeepsDirection() {
        Sort sort = ProductSort.resolve(Sort.by(Sort.Order.asc("createdAt")));

        assertThat(sort).containsExactly(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("name continua aceito com a direção pedida")
    void nameKeepsDirection() {
        Sort sort = ProductSort.resolve(Sort.by(Sort.Order.asc("name")));

        assertThat(sort).containsExactly(Sort.Order.asc("name"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("campo desconhecido é ignorado e cai na ordem padrão")
    void unknownPropertyFallsBackToDefault() {
        Sort sort = ProductSort.resolve(Sort.by(Sort.Order.asc("bestSelling"), Sort.Order.desc("category.name")));

        assertThat(sort).containsExactly(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("campo desconhecido junto com price mantém só o price")
    void mixedKeepsOnlyAllowed() {
        Sort sort = ProductSort.resolve(Sort.by(Sort.Order.asc("xyz"), Sort.Order.asc("price")));

        assertThat(sort).containsExactly(Sort.Order.asc("minPrice"), Sort.Order.asc("id"));
    }

    @Test
    @DisplayName("resolve(Pageable) preserva página e tamanho")
    void pageableKeepsPageAndSize() {
        Pageable resolved = ProductSort.resolve(PageRequest.of(2, 20, Sort.by(Sort.Order.desc("price"))));

        assertThat(resolved.getPageNumber()).isEqualTo(2);
        assertThat(resolved.getPageSize()).isEqualTo(20);
        assertThat(resolved.getSort()).containsExactly(Sort.Order.desc("minPrice"), Sort.Order.asc("id"));
    }
}
