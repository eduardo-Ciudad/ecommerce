package com.eduardo.ecomerce.service.recovery;

import com.eduardo.ecomerce.domain.order.Order;
import com.eduardo.ecomerce.domain.orderitem.OrderItem;
import com.eduardo.ecomerce.domain.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RecoveryMessageBuilderTest {

    private final RecoveryMessageBuilder builder = new RecoveryMessageBuilder("https://www.gabikidstore.com/");

    private static OrderItem item(String name, String size, String color, int quantity, String price) {
        OrderItem item = new OrderItem();
        item.setProductName(name);
        item.setSize(size);
        item.setColor(color);
        item.setQuantity(quantity);
        item.setUnitPrice(new BigDecimal(price));
        return item;
    }

    private static Order order(List<OrderItem> items, String total) {
        User user = new User();
        user.setName("Ana Paula Souza");
        Order order = new Order();
        order.setId(UUID.fromString("0f4f3a51-7c2e-4c5d-9a6f-3f0c2b9d1e10"));
        order.setUser(user);
        order.setTotal(new BigDecimal(total));
        order.getItems().addAll(items);
        return order;
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "17996247172, 5517996247172",
            "(17) 99624-7172, 5517996247172",
            "1732341234, 551732341234",
            "5517996247172, 5517996247172",
            "996247172, ",
            "'', "
    })
    void shouldNormalizeWhatsappNumber(String phone, String expected) {
        assertThat(RecoveryMessageBuilder.whatsappNumber(phone)).isEqualTo(expected);
    }

    @Test
    void shouldReturnNullWhatsappForMissingPhone() {
        assertThat(RecoveryMessageBuilder.whatsappNumber(null)).isNull();
    }

    @Test
    void shouldBuildReorderLinkWithoutDoubleSlash() {
        UUID id = UUID.randomUUID();

        assertThat(builder.reorderLink(id)).isEqualTo("https://www.gabikidstore.com/refazer-pedido.html?order=" + id);
    }

    @Test
    void shouldDescribeOneTwoAndManyProductsWithoutRepeating() {
        OrderItem a = item("Conjunto Verão", "4", "Azul", 1, "89.90");
        OrderItem aOtherSize = item("Conjunto Verão", "6", "Azul", 1, "89.90");
        OrderItem b = item("Short Moletinho", "4", null, 1, "49.90");
        OrderItem c = item("Pijama", "4", null, 1, "59.90");
        OrderItem d = item("Vestido", "4", null, 1, "99.90");

        assertThat(RecoveryMessageBuilder.describeProducts(List.of(a, aOtherSize))).isEqualTo("Conjunto Verão");
        assertThat(RecoveryMessageBuilder.describeProducts(List.of(a, b))).isEqualTo("Conjunto Verão e Short Moletinho");
        assertThat(RecoveryMessageBuilder.describeProducts(List.of(a, b, c))).isEqualTo("Conjunto Verão, Short Moletinho e mais 1 item");
        assertThat(RecoveryMessageBuilder.describeProducts(List.of(a, b, c, d))).isEqualTo("Conjunto Verão, Short Moletinho e mais 2 itens");
    }

    @Test
    void shouldBuildWhatsappTextWithFirstNameProductsAndLink() {
        Order order = order(List.of(item("Conjunto Verão", "4", "Azul", 2, "89.90")), "205.30");

        String text = builder.whatsappText(order);

        assertThat(text)
                .startsWith("Oi, Ana! Aqui é da GabiKids.")
                .contains("seu pedido com Conjunto Verão ficou aguardando pagamento")
                .contains(builder.reorderLink(order.getId()));
    }

    @Test
    void shouldBuildEmailBodyWithItemsTotalAndLink() {
        Order order = order(List.of(
                item("Conjunto Verão", "4", "Azul", 2, "89.90"),
                item("Short Moletinho", "6", null, 1, "1249.50")
        ), "1455.20");

        String body = builder.emailBody(order);

        assertThat(body)
                .startsWith("Oi, Ana!")
                .contains("- Conjunto Verão (tam. 4, cor Azul) x2 — R$ 89,90")
                .contains("- Short Moletinho (tam. 6) x1 — R$ 1.249,50")
                .contains("Total do pedido: R$ 1.455,20")
                .contains("Finalizar meu pedido: " + builder.reorderLink(order.getId()));
        assertThat(builder.emailSubject()).isEqualTo("Seu pedido na GabiKids ficou esperando por você");
    }

    @Test
    void shouldFallBackWhenNameIsMissing() {
        assertThat(RecoveryMessageBuilder.firstName("  ")).isEqualTo("tudo bem");
        assertThat(RecoveryMessageBuilder.firstName(null)).isEqualTo("tudo bem");
    }
}
