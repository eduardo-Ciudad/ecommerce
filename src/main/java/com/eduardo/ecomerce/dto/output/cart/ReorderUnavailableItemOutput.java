package com.eduardo.ecomerce.dto.output.cart;

public record ReorderUnavailableItemOutput(
        String productName,
        String size,
        String color,
        int requested,
        int available
) {
}
