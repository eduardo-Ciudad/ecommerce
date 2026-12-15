package com.eduardo.ecomerce.dto.output.order;

public record BlingContactOutput(
        Long id,
        String name,
        String document,
        String phone
) {
}
