package com.eduardo.ecomerce.controller;

import com.eduardo.ecomerce.domain.order.OrderStatus;
import com.eduardo.ecomerce.dto.input.order.CreateLocalSaleInput;
import com.eduardo.ecomerce.dto.input.order.CreateOrderInput;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.order.OrderOutput;
import com.eduardo.ecomerce.infra.security.SecurityUtils;
import com.eduardo.ecomerce.service.OrderService;
import com.eduardo.ecomerce.dto.output.order.BlingContactOutput;
import com.eduardo.ecomerce.service.bling.BlingContactSearchService;
import com.eduardo.ecomerce.service.bling.BlingOrderSyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
@Tag(name = "Pedidos", description = "Endpoints para criação e gerenciamento de pedidos")
public class OrderController {

    private final OrderService orderService;
    private final BlingOrderSyncService blingOrderSyncService;
    private final BlingContactSearchService blingContactSearchService;

    @PostMapping
    @Operation(summary = "Criar pedido", description = "Cria um novo pedido a partir dos itens do carrinho do usuário autenticado")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Pedido criado com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "422", description = "Erro de regra de negócio, ex: carrinho vazio ou estoque insuficiente")
    })
    public ResponseEntity<OrderOutput> create(@RequestBody @Valid CreateOrderInput input) {
        UUID userId = SecurityUtils.getAuthenticatedUserId();
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.create(userId, input));
    }

    @GetMapping
    @Operation(summary = "Listar pedidos", description = "Retorna todos os pedidos do usuário autenticado")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Lista de pedidos retornada com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado")
    })
    public ResponseEntity<PageResponse<OrderOutput>> findAll(
            @PageableDefault(size = 20) Pageable pageable) {
        UUID userId = SecurityUtils.getAuthenticatedUserId();
        return ResponseEntity.ok(orderService.findByUserId(userId, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Buscar pedido por ID", description = "Retorna os dados de um pedido específico do usuário autenticado")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Pedido encontrado"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "404", description = "Pedido não encontrado")
    })
    public ResponseEntity<OrderOutput> findById(@PathVariable UUID id) {
        UUID userId = SecurityUtils.getAuthenticatedUserId();
        return ResponseEntity.ok(orderService.findByUserIdAndOrderId(userId, id));
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Atualizar status do pedido", description = "Atualiza o status de um pedido. Requer perfil ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Status atualizado com sucesso"),
            @ApiResponse(responseCode = "403", description = "Sem permissão para atualizar status"),
            @ApiResponse(responseCode = "404", description = "Pedido não encontrado")
    })
    public ResponseEntity<OrderOutput> updateStatus(@PathVariable UUID id, @RequestBody OrderStatus status) {
        return ResponseEntity.ok(orderService.updateStatus(id, status));
    }
    @GetMapping("/admin")
    public ResponseEntity<PageResponse<OrderOutput>> findAllAdmin (
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(orderService.findAll(pageable));
    }

    @PostMapping("/admin/local-sales")
    @Operation(summary = "Registrar venda local", description = "Registra uma venda feita no balcão da loja: baixa o estoque, "
            + "conclui o pedido como entregue e envia ao Bling. Requer perfil ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Venda registrada"),
            @ApiResponse(responseCode = "400", description = "Dados inválidos"),
            @ApiResponse(responseCode = "403", description = "Sem permissão"),
            @ApiResponse(responseCode = "404", description = "Variante não encontrada"),
            @ApiResponse(responseCode = "422", description = "Estoque insuficiente ou desconto inválido")
    })
    public ResponseEntity<OrderOutput> createLocalSale(@RequestBody @Valid CreateLocalSaleInput input) {
        UUID adminId = SecurityUtils.getAuthenticatedUserId();
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.createLocalSale(adminId, input));
    }

    @GetMapping("/admin/local-sales/customers")
    @Operation(summary = "Buscar cliente no Bling", description = "Busca contatos já cadastrados no Bling por nome, celular ou CPF "
            + "para a venda no balcão. Termos com menos de 3 caracteres devolvem lista vazia. Requer perfil ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Contatos encontrados (até 10)"),
            @ApiResponse(responseCode = "403", description = "Sem permissão"),
            @ApiResponse(responseCode = "502", description = "Falha ao consultar o Bling")
    })
    public ResponseEntity<List<BlingContactOutput>> searchLocalSaleCustomers(
            @RequestParam(name = "q", defaultValue = "") String q) {
        return ResponseEntity.ok(blingContactSearchService.search(q));
    }

    @PostMapping("/admin/{id}/bling/resend")
    @Operation(summary = "Reenviar pedido ao Bling", description = "Reenvia ao Bling um pedido pago que falhou ou não foi enviado. Requer perfil ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Reenvio executado; o resultado está em bling.status"),
            @ApiResponse(responseCode = "403", description = "Sem permissão"),
            @ApiResponse(responseCode = "404", description = "Pedido não encontrado"),
            @ApiResponse(responseCode = "422", description = "Envio desligado ou pedido não pode ser reenviado")
    })
    public ResponseEntity<OrderOutput> resendToBling(@PathVariable UUID id) {
        blingOrderSyncService.resend(id);
        return ResponseEntity.ok(orderService.findByIdForAdmin(id));
    }

    @PutMapping("/{id}/cancel")
    @Operation(summary = "Cancelar pedido", description = "Permite que o cliente cancele o próprio pedido, desde que ainda esteja pendente e sem pagamento iniciado")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Pedido cancelado com sucesso"),
            @ApiResponse(responseCode = "401", description = "Usuário não autenticado"),
            @ApiResponse(responseCode = "404", description = "Pedido não encontrado"),
            @ApiResponse(responseCode = "422", description = "Pedido não pode mais ser cancelado")
    })
    public ResponseEntity<OrderOutput> cancel(@PathVariable UUID id) {
        UUID userId = SecurityUtils.getAuthenticatedUserId();
        return ResponseEntity.ok(orderService.cancelByCustomer(userId, id));
    }
}
