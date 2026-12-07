package com.eduardo.ecomerce.service.recovery;

import com.eduardo.ecomerce.domain.order.Order;
import com.eduardo.ecomerce.domain.orderitem.OrderItem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Monta os textos de recuperação (WhatsApp e e-mail) de um pedido não pago. */
@Component
public class RecoveryMessageBuilder {

    static final String EMAIL_SUBJECT = "Seu pedido na GabiKids ficou esperando por você";
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    private final String frontendUrl;

    public RecoveryMessageBuilder(@Value("${app.frontend-url}") String frontendUrl) {
        this.frontendUrl = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
    }

    /** Número no formato do wa.me (55 + DDD + número) ou null quando o telefone não é um celular/fixo brasileiro. */
    public static String whatsappNumber(String phone) {
        if (phone == null) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() == 10 || digits.length() == 11) {
            return "55" + digits;
        }
        if (digits.startsWith("55") && (digits.length() == 12 || digits.length() == 13)) {
            return digits;
        }
        return null;
    }

    public String reorderLink(UUID orderId) {
        return frontendUrl + "/refazer-pedido.html?order=" + orderId;
    }

    public String whatsappText(Order order) {
        return "Oi, " + firstName(customerName(order)) + "! Aqui é da GabiKids. "
                + "Vi que seu pedido com " + describeProducts(order.getItems())
                + " ficou aguardando pagamento e acabou expirando. "
                + "Aconteceu algum problema na hora de pagar? "
                + "Separei as peças pra você aqui: " + reorderLink(order.getId()) + " "
                + "Dá pra pagar no Pix ou parcelar no cartão. "
                + "Qualquer dúvida é só responder por aqui.";
    }

    public String emailSubject() {
        return EMAIL_SUBJECT;
    }

    public String emailBody(Order order) {
        StringBuilder body = new StringBuilder();
        body.append("Oi, ").append(firstName(customerName(order))).append("!\n\n");
        body.append("Seu pedido na GabiKids ficou aguardando pagamento e acabou expirando. ");
        body.append("Separamos as peças pra você finalizar quando quiser:\n\n");
        for (OrderItem item : order.getItems()) {
            body.append("- ").append(item.getProductName()).append(describeVariant(item))
                    .append(" x").append(item.getQuantity())
                    .append(" — ").append(formatMoney(item.getUnitPrice())).append("\n");
        }
        body.append("\nTotal do pedido: ").append(formatMoney(order.getTotal())).append("\n\n");
        body.append("Finalizar meu pedido: ").append(reorderLink(order.getId())).append("\n\n");
        body.append("Dá pra pagar no Pix ou parcelar no cartão. ");
        body.append("Se aconteceu algum problema na hora de pagar, é só responder este e-mail que a gente ajuda.\n\n");
        body.append("Um abraço,\nGabiKids");
        return body.toString();
    }

    static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "tudo bem";
        }
        return fullName.trim().split("\\s+")[0];
    }

    /** "A", "A e B" ou "A, B e mais N itens", sem repetir o mesmo produto. */
    static String describeProducts(List<OrderItem> items) {
        List<String> names = new ArrayList<>();
        for (OrderItem item : items) {
            if (item.getProductName() != null && !names.contains(item.getProductName())) {
                names.add(item.getProductName());
            }
        }
        if (names.isEmpty()) {
            return "suas peças";
        }
        if (names.size() == 1) {
            return names.get(0);
        }
        if (names.size() == 2) {
            return names.get(0) + " e " + names.get(1);
        }
        int others = names.size() - 2;
        return names.get(0) + ", " + names.get(1) + " e mais " + others + (others == 1 ? " item" : " itens");
    }

    private static String customerName(Order order) {
        return order.getUser() != null && order.getUser().getName() != null
                ? order.getUser().getName()
                : order.getRecipientName();
    }

    private static String describeVariant(OrderItem item) {
        List<String> parts = new ArrayList<>();
        if (item.getSize() != null && !item.getSize().isBlank()) {
            parts.add("tam. " + item.getSize());
        }
        if (item.getColor() != null && !item.getColor().isBlank()) {
            parts.add("cor " + item.getColor());
        }
        return parts.isEmpty() ? "" : " (" + String.join(", ", parts) + ")";
    }

    static String formatMoney(BigDecimal value) {
        return String.format(PT_BR, "R$ %,.2f", value == null ? BigDecimal.ZERO : value);
    }
}
