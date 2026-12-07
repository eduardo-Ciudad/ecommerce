package com.eduardo.ecomerce.dto.output.cart;

import java.util.List;

public record ReorderOutput(
        CartOutput cart,
        List<ReorderUnavailableItemOutput> unavailable
) {
}
