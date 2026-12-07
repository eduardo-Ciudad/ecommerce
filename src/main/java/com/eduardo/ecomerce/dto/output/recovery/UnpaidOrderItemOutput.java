package com.eduardo.ecomerce.dto.output.recovery;

import java.math.BigDecimal;

public record UnpaidOrderItemOutput(
        String productName,
        String size,
        String color,
        Integer quantity,
        BigDecimal unitPrice,
        String imageUrl
) {
}
