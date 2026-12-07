package com.eduardo.ecomerce.controller;

import com.eduardo.ecomerce.domain.recovery.RecoverySituation;
import com.eduardo.ecomerce.dto.input.recovery.RecoveryContactInput;
import com.eduardo.ecomerce.dto.input.recovery.RecoveryEmailInput;
import com.eduardo.ecomerce.dto.output.recovery.RecoveryContactOutput;
import com.eduardo.ecomerce.dto.output.recovery.RecoveryTemplateOutput;
import com.eduardo.ecomerce.dto.output.recovery.UnpaidOrderOutput;
import com.eduardo.ecomerce.infra.security.SecurityUtils;
import com.eduardo.ecomerce.service.recovery.OrderRecoveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin/recovery")
@RequiredArgsConstructor
@Tag(name = "Recuperação de pedidos", description = "Pedidos do site cancelados sem pagamento e contatos de recuperação. Requer perfil ADMIN.")
public class AdminRecoveryController {

    private final OrderRecoveryService recoveryService;

    @GetMapping("/orders")
    @Operation(summary = "Pedidos não pagos", description = "O pedido não pago mais recente de cada cliente na janela, com tentativas, contatos e situação")
    public ResponseEntity<List<UnpaidOrderOutput>> unpaidOrders(
            @RequestParam(defaultValue = "30") int days,
            @RequestParam(required = false) RecoverySituation situation) {
        return ResponseEntity.ok(recoveryService.listUnpaid(days, situation));
    }

    @GetMapping("/orders/{id}/template")
    @Operation(summary = "Modelos de mensagem", description = "Texto do WhatsApp e assunto/corpo do e-mail já preenchidos para o pedido")
    public ResponseEntity<RecoveryTemplateOutput> template(@PathVariable UUID id) {
        return ResponseEntity.ok(recoveryService.template(id));
    }

    @PostMapping("/orders/{id}/contacts")
    @Operation(summary = "Registrar contato", description = "Registra um contato feito fora do sistema, como a abertura do WhatsApp")
    public ResponseEntity<RecoveryContactOutput> registerContact(@PathVariable UUID id,
                                                                 @RequestBody @Valid RecoveryContactInput input) {
        RecoveryContactOutput contact = recoveryService.registerContact(
                id, input.channel(), input.note(), SecurityUtils.getAuthenticatedUserId());
        return ResponseEntity.status(HttpStatus.CREATED).body(contact);
    }

    @PostMapping("/orders/{id}/email")
    @Operation(summary = "Enviar e-mail de recuperação", description = "Envia o e-mail ao cliente e registra o contato; bloqueia reenvio no mesmo pedido por 3 dias")
    public ResponseEntity<RecoveryContactOutput> sendEmail(@PathVariable UUID id,
                                                           @RequestBody @Valid RecoveryEmailInput input) {
        RecoveryContactOutput contact = recoveryService.sendEmail(
                id, input.subject(), input.body(), SecurityUtils.getAuthenticatedUserId());
        return ResponseEntity.status(HttpStatus.CREATED).body(contact);
    }
}
