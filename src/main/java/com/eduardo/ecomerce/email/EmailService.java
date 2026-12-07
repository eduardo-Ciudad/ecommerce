package com.eduardo.ecomerce.email;

import com.eduardo.ecomerce.dto.output.order.OrderOutput;
import com.eduardo.ecomerce.dto.output.orderitem.OrderItemOutput;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String sender;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    @Value("${app.admin-email}")
    private String adminEmail;

    @Async
    public void sendPasswordChangeEmail(String recipient, String token) {
        try {
            String link = frontendUrl + "/confirmar-alteracao-senha.html?token=" + token;

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(sender);
            message.setTo(recipient);
            message.setSubject("Confirme a alteração de senha - GabiKids");
            message.setText(
                    "Olá!\n\n" +
                            "Recebemos uma solicitação para alterar a senha da sua conta na GabiKids.\n\n" +
                            "Para confirmar a alteração, clique no link abaixo:\n\n" +
                            link + "\n\n" +
                            "Este link expira em 1 hora.\n\n" +
                            "Se você não solicitou essa alteração, ignore este email e sua senha permanecerá a mesma."
            );

            mailSender.send(message);
            log.info("Email de alteração de senha enviado para {}", recipient);
        } catch (Exception e) {
            log.error("Erro ao enviar email de alteração de senha para {}: {}", recipient, e.getMessage());
        }
    }

    @Async
    public void sendPasswordResetEmail(String recipient, String token) {
        try {
            String link = frontendUrl + "/resetar-senha.html?token=" + token;

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(sender);
            message.setTo(recipient);
            message.setSubject("Recuperação de senha - GabiKids");
            message.setText(
                    "Olá!\n\n" +
                            "Recebemos uma solicitação para recuperar a senha da sua conta na GabiKids.\n\n" +
                            "Para criar uma nova senha, clique no link abaixo:\n\n" +
                            link + "\n\n" +
                            "Este link expira em 1 hora.\n\n" +
                            "Se você não solicitou essa recuperação, ignore este email."
            );

            mailSender.send(message);
            log.info("Email de reset de senha enviado para {}", recipient);
        } catch (Exception e) {
            log.error("Erro ao enviar email de reset de senha para {}: {}", recipient, e.getMessage());
        }
    }

    @Async
    public void sendVerificationEmail(String recipient, String token) {
        try {
            String link = frontendUrl + "/verificar-email.html?token=" + token;

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(sender);
            message.setTo(recipient);
            message.setSubject("Confirme seu email - GabiKids");
            message.setText(
                    "Olá!\n\n" +
                            "Obrigado por se cadastrar na GabiKids.\n\n" +
                            "Para ativar sua conta, clique no link abaixo:\n\n" +
                            link + "\n\n" +
                            "Este link expira em 1 hora.\n\n" +
                            "Se você não criou esta conta, ignore este email."
            );

            mailSender.send(message);
            log.info("Email de verificação enviado para {}", recipient);
        } catch (Exception e) {
            log.error("Erro ao enviar email de verificação para {}: {}", recipient, e.getMessage());
        }
    }

    /** Alerta operacional para o e-mail administrativo (ex.: pagamento confirmado em pedido já expirado). */
    @Async
    public void sendAdminAlert(String subject, String text) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(sender);
            message.setTo(adminEmail);
            message.setSubject("[Alerta] " + subject + " — GabiKids");
            message.setText(text);

            mailSender.send(message);
            log.info("Alerta enviado ao admin: {}", subject);
        } catch (Exception e) {
            log.error("Falha ao enviar alerta ao admin: {}", subject, e);
        }
    }

    /** Envio síncrono: quem chama precisa saber se o e-mail saiu (a falha propaga como MailException). */
    public void sendPlainText(String recipient, String subject, String body) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        mailSender.send(message);
        log.info("Email enviado — assunto: {}", subject);
    }

    @Async
    public void sendNewOrderNotification(OrderOutput order, String customerEmail) {
        try {
            StringBuilder itemsText = new StringBuilder();
            for (OrderItemOutput item : order.items()) {
                itemsText.append("- ")
                        .append(item.productName())
                        .append(describeVariant(item))
                        .append(" x")
                        .append(item.quantity())
                        .append(" — R$ ").append(item.unitPrice())
                        .append(describeCodes(item))
                        .append("\n");
            }
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(sender);
            message.setTo(adminEmail);
            message.setSubject("Novo pedido recebido — GabiKids");
            message.setText(
                    "Um novo pedido foi realizado!\n\n" +
                            "Pedido: " + order.id() + "\n" +
                            "Cliente: " + order.recipientName() + " (" + customerEmail + ")\n" +
                            "Total: R$ " + order.total() + "\n\n" +
                            "Itens:\n" + itemsText +
                            "\nEndereço de entrega:\n" +
                            order.recipientStreet() + ", " + order.recipientNumber() +
                            " - " + order.recipientNeighborhood() + "\n" +
                            order.recipientCity() + "/" + order.recipientState() +
                            " - CEP " + order.recipientCep()
            );

            mailSender.send(message);
            log.info("Email de novo pedido enviado — orderId: {}", order.id());
        } catch (Exception e) {
            log.error("Erro ao enviar email de novo pedido — orderId: {}: {}", order.id(), e.getMessage());
        }
    }

    private String describeVariant(OrderItemOutput item) {
        List<String> parts = new ArrayList<>();
        if (item.size() != null && !item.size().isBlank()) {
            parts.add("tam. " + item.size());
        }
        if (item.color() != null && !item.color().isBlank()) {
            parts.add("cor " + item.color());
        }
        return parts.isEmpty() ? "" : " (" + String.join(", ", parts) + ")";
    }

    private String describeCodes(OrderItemOutput item) {
        List<String> parts = new ArrayList<>();
        if (item.sku() != null && !item.sku().isBlank()) {
            parts.add("SKU: " + item.sku());
        }
        if (item.gtin() != null && !item.gtin().isBlank()) {
            parts.add("EAN: " + item.gtin());
        }
        return parts.isEmpty() ? "" : " — " + String.join(" | ", parts);
    }

}