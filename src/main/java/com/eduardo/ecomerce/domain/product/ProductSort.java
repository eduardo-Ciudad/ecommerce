package com.eduardo.ecomerce.domain.product;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.ArrayList;
import java.util.List;

public final class ProductSort {

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("createdAt"));
    private static final Sort TIE_BREAKER = Sort.by(Sort.Order.asc("id"));

    private ProductSort() {
    }

    public static Pageable resolve(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), resolve(pageable.getSort()));
    }

    static Sort resolve(Sort requested) {
        List<Sort.Order> allowed = new ArrayList<>();
        for (Sort.Order order : requested) {
            switch (order.getProperty()) {
                case "price" -> allowed.add(new Sort.Order(order.getDirection(), "minPrice"));
                case "createdAt", "name" -> allowed.add(new Sort.Order(order.getDirection(), order.getProperty()));
                default -> { }
            }
        }
        Sort base = allowed.isEmpty() ? DEFAULT_SORT : Sort.by(allowed);
        return base.and(TIE_BREAKER);
    }
}
