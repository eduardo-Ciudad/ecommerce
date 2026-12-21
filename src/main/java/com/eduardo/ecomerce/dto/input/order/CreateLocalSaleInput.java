package com.eduardo.ecomerce.dto.input.order;

import com.eduardo.ecomerce.domain.order.LocalPaymentMethod;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Venda de balcão registrada pelo admin: sem carrinho, frete nem endereço.
 * Com blingContactId a venda usa um contato já cadastrado no Bling; sem ele, nome e celular viram o contato.
 */
public record CreateLocalSaleInput(
        @NotEmpty(message = "Informe ao menos um item")
        List<@Valid @NotNull Item> items,

        @NotNull(message = "Informe a forma de pagamento")
        LocalPaymentMethod paymentMethod,

        @NotBlank(message = "Informe o nome do cliente")
        @Size(max = 100, message = "Nome do cliente deve ter no máximo 100 caracteres")
        String customerName,

        @Pattern(regexp = "^\\(?\\d{2}\\)?[\\s-]?\\d{4,5}-?\\d{4}$", message = "Celular inválido")
        String customerPhone,

        @Size(max = 18, message = "CPF/CNPJ deve ter no máximo 18 caracteres")
        String customerDocument,

        @DecimalMin(value = "0.00", message = "Desconto não pode ser negativo")
        @Digits(integer = 8, fraction = 2, message = "Desconto inválido")
        BigDecimal discountAmount,

        @Positive(message = "Contato do Bling inválido")
        Long blingContactId,

        @Size(max = 500, message = "Observação deve ter no máximo 500 caracteres")
        String notes
) {
    public CreateLocalSaleInput(List<Item> items, LocalPaymentMethod paymentMethod, String customerName,
                                String customerPhone, String customerDocument, BigDecimal discountAmount) {
        this(items, paymentMethod, customerName, customerPhone, customerDocument, discountAmount, null, null);
    }

    public CreateLocalSaleInput(List<Item> items, LocalPaymentMethod paymentMethod, String customerName,
                                String customerPhone, String customerDocument, BigDecimal discountAmount,
                                Long blingContactId) {
        this(items, paymentMethod, customerName, customerPhone, customerDocument, discountAmount, blingContactId, null);
    }

    /** Sem contato escolhido do Bling, o celular é obrigatório porque o Bling exige ao criar o contato. */
    @JsonIgnore
    @AssertTrue(message = "Celular é obrigatório")
    public boolean isCustomerPhoneOrContact() {
        return blingContactId != null || (customerPhone != null && !customerPhone.isBlank());
    }

    public record Item(
            UUID variantId,

            @Size(max = 100, message = "Descrição do item avulso deve ter no máximo 100 caracteres")
            String description,

            @NotNull(message = "Informe a quantidade")
            @Min(value = 1, message = "Quantidade deve ser no mínimo 1")
            Integer quantity,

            @DecimalMin(value = "0.01", message = "Preço deve ser maior que zero")
            @Digits(integer = 8, fraction = 2, message = "Preço inválido")
            BigDecimal unitPrice
    ) {
        public Item(UUID variantId, Integer quantity) {
            this(variantId, null, quantity, null);
        }

        public Item(UUID variantId, Integer quantity, BigDecimal unitPrice) {
            this(variantId, null, quantity, unitPrice);
        }

        public static Item avulso(String description, Integer quantity, BigDecimal unitPrice) {
            return new Item(null, description, quantity, unitPrice);
        }

        @JsonIgnore
        public boolean isAvulso() {
            return variantId == null && description != null && !description.isBlank();
        }

        @JsonIgnore
        @AssertTrue(message = "Informe a variante ou a descrição do item avulso, nunca os dois")
        public boolean isVarianteOuDescricao() {
            boolean hasDescription = description != null && !description.isBlank();
            return (variantId != null) != hasDescription;
        }

        @JsonIgnore
        @AssertTrue(message = "Item avulso precisa de preço")
        public boolean isAvulsoComPreco() {
            return !isAvulso() || unitPrice != null;
        }
    }
}
