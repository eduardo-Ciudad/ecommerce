package com.eduardo.ecomerce.dto.input.order;

import com.eduardo.ecomerce.domain.order.LocalPaymentMethod;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreateLocalSaleInputValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static CreateLocalSaleInput input(String name, String phone, String document) {
        return new CreateLocalSaleInput(
                List.of(new CreateLocalSaleInput.Item(UUID.randomUUID(), 1)),
                LocalPaymentMethod.CASH, name, phone, document, null);
    }

    private static Set<String> invalidFields(CreateLocalSaleInput input) {
        Set<ConstraintViolation<CreateLocalSaleInput>> violations = validator.validate(input);
        return violations.stream().map(v -> v.getPropertyPath().toString()).collect(java.util.stream.Collectors.toSet());
    }

    @Test
    void nomeECelular_semCpf_valido() {
        assertThat(validator.validate(input("Cris vizinha", "(17) 99624-7172", null))).isEmpty();
    }

    @Test
    void comCpf_valido() {
        assertThat(validator.validate(input("Cris vizinha", "17996247172", "529.982.247-25"))).isEmpty();
    }

    @Test
    void semNome_invalido() {
        assertThat(invalidFields(input("  ", "(17) 99624-7172", null))).containsExactly("customerName");
    }

    @Test
    void semCelular_invalido() {
        assertThat(invalidFields(input("Cris vizinha", null, null))).containsExactly("customerPhoneOrContact");
    }

    private static CreateLocalSaleInput inputWithContact(String phone, Long blingContactId) {
        return new CreateLocalSaleInput(
                List.of(new CreateLocalSaleInput.Item(UUID.randomUUID(), 1)),
                LocalPaymentMethod.CASH, "Cris vizinha", phone, null, null, blingContactId);
    }

    @Test
    void contatoDoBlingSemCelular_valido() {
        assertThat(validator.validate(inputWithContact(null, 123L))).isEmpty();
    }

    @Test
    void contatoDoBlingComCelularInvalido_invalido() {
        assertThat(invalidFields(inputWithContact("9962-71", 123L))).containsExactly("customerPhone");
    }

    @Test
    void contatoDoBlingComIdZero_invalido() {
        assertThat(invalidFields(inputWithContact("17996247172", 0L))).containsExactly("blingContactId");
    }

    @Test
    void celularEmFormatoInvalido_invalido() {
        assertThat(invalidFields(input("Cris vizinha", "9962-71", null))).containsExactly("customerPhone");
    }

    private static Set<String> invalidFieldsForPrice(String price) {
        CreateLocalSaleInput input = new CreateLocalSaleInput(
                List.of(new CreateLocalSaleInput.Item(UUID.randomUUID(), 1, price == null ? null : new BigDecimal(price))),
                LocalPaymentMethod.CASH, "Cris vizinha", "17996247172", null, null);
        return invalidFields(input);
    }

    @Test
    void precoManualNulo_valido() {
        assertThat(invalidFieldsForPrice(null)).isEmpty();
    }

    @Test
    void precoManualPositivo_valido() {
        assertThat(invalidFieldsForPrice("39.90")).isEmpty();
    }

    @Test
    void precoManualZero_invalido() {
        assertThat(invalidFieldsForPrice("0.00")).containsExactly("items[0].unitPrice");
    }

    @Test
    void precoManualNegativo_invalido() {
        assertThat(invalidFieldsForPrice("-1.00")).containsExactly("items[0].unitPrice");
    }

    @Test
    void precoManualComTresCasas_invalido() {
        assertThat(invalidFieldsForPrice("39.999")).containsExactly("items[0].unitPrice");
    }
    private static Set<String> invalidFieldsForItem(CreateLocalSaleInput.Item item) {
        return invalidFields(new CreateLocalSaleInput(
                List.of(item), LocalPaymentMethod.CASH, "Cris vizinha", "17996247172", null, null));
    }

    @Test
    void itemAvulsoComDescricaoEPreco_valido() {
        assertThat(invalidFieldsForItem(CreateLocalSaleInput.Item.avulso("Laço de cabelo", 2, new BigDecimal("12.00")))).isEmpty();
    }

    @Test
    void itemAvulsoSemPreco_invalido() {
        assertThat(invalidFieldsForItem(CreateLocalSaleInput.Item.avulso("Laço de cabelo", 1, null)))
                .containsExactly("items[0].avulsoComPreco");
    }

    @Test
    void itemSemVarianteESemDescricao_invalido() {
        assertThat(invalidFieldsForItem(new CreateLocalSaleInput.Item(null, "  ", 1, new BigDecimal("12.00"))))
                .containsExactly("items[0].varianteOuDescricao");
    }

    @Test
    void itemComVarianteEDescricao_invalido() {
        assertThat(invalidFieldsForItem(new CreateLocalSaleInput.Item(UUID.randomUUID(), "Laço", 1, null)))
                .containsExactly("items[0].varianteOuDescricao");
    }

    @Test
    void itemAvulsoComDescricaoLonga_invalido() {
        assertThat(invalidFieldsForItem(CreateLocalSaleInput.Item.avulso("x".repeat(101), 1, new BigDecimal("12.00"))))
                .containsExactly("items[0].description");
    }

    private static CreateLocalSaleInput inputWithNotes(String notes) {
        return new CreateLocalSaleInput(
                List.of(new CreateLocalSaleInput.Item(UUID.randomUUID(), 1)),
                LocalPaymentMethod.CASH, "Cris vizinha", "17996247172", null, null, null, notes);
    }

    @Test
    void observacaoCom500Caracteres_valido() {
        assertThat(validator.validate(inputWithNotes("a".repeat(500)))).isEmpty();
    }

    @Test
    void observacaoCom501Caracteres_invalido() {
        assertThat(invalidFields(inputWithNotes("a".repeat(501)))).containsExactly("notes");
    }

    @Test
    void semObservacao_valido() {
        assertThat(validator.validate(inputWithNotes(null))).isEmpty();
    }
}
