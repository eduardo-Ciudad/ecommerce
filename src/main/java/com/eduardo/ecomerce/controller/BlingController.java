package com.eduardo.ecomerce.controller;

import com.eduardo.ecomerce.dto.output.bling.AuthorizationUrlOutput;
import com.eduardo.ecomerce.dto.output.bling.BlingSyncStatusOutput;
import com.eduardo.ecomerce.dto.output.bling.ProductResyncResult;
import com.eduardo.ecomerce.dto.output.bling.SyncProductsResult;
import com.eduardo.ecomerce.service.BlingService;
import com.eduardo.ecomerce.service.bling.BlingFullSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

 @Slf4j
@RestController
@RequestMapping("/bling")
@RequiredArgsConstructor
public class BlingController {

    private final BlingService blingService;
    private final BlingFullSyncService blingFullSyncService;

    @GetMapping("/authorize")
    public ResponseEntity<AuthorizationUrlOutput> authorize() {
        String authorizationUrl = blingService.buildAuthorizationUrl();
        return ResponseEntity.ok(new AuthorizationUrlOutput(authorizationUrl));
    }

     @GetMapping("/callback")
     public ResponseEntity<String> callback(
             @RequestParam String code,
             @RequestParam String state
     ) {
         blingService.validateState(state);
         blingService.handleAuthorizationCode(code);
         return ResponseEntity.ok("Integração com o Bling autorizada com sucesso.");
     }

    @PostMapping("/sync/categories")
    public ResponseEntity<String> syncCategories() {
        blingService.syncCategories();
        return ResponseEntity.ok("Sincronização de categorias concluída.");
    }

     @PostMapping("/sync/products")
     public ResponseEntity<SyncProductsResult> syncProducts(
             @RequestParam(required = false) Integer maxPages
     ) {
         SyncProductsResult result = maxPages != null ? blingService.syncProducts(maxPages) : blingService.syncProducts();
         return ResponseEntity.ok(result);
     }

    /** Sync completo (categorias + produtos) em background; acompanhar por GET /bling/sync/status. */
    @PostMapping("/sync/full")
    public ResponseEntity<BlingSyncStatusOutput> startFullSync() {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(blingFullSyncService.start());
    }

    /** Ressincroniza só um produto (botão do admin); 409 se o sync completo estiver rodando. */
    @PostMapping("/sync/product/{productId}")
    public ResponseEntity<ProductResyncResult> resyncProduct(@PathVariable UUID productId) {
        return ResponseEntity.ok(blingFullSyncService.resyncProduct(productId));
    }

    /** Sincroniza pelo ID do Bling, inclusive produto que ainda não existe no site; 409 se o sync completo estiver rodando. */
    @PostMapping("/sync/product/by-bling-id/{blingProductId}")
    public ResponseEntity<ProductResyncResult> resyncProductByBlingId(@PathVariable Long blingProductId) {
        return ResponseEntity.ok(blingFullSyncService.resyncProductByBlingId(blingProductId));
    }

    @GetMapping("/sync/status")
    public ResponseEntity<BlingSyncStatusOutput> syncStatus() {
        return blingFullSyncService.getLatestStatus()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

     @GetMapping("/debug/inspect")
     public ResponseEntity<String> debugInspect(
             @RequestParam(required = false) Long sampleProductId
     ) {
         blingService.debugInspectBlingContract(sampleProductId);
         return ResponseEntity.ok("Diagnóstico executado, verifique os logs da aplicação.");
     }

     @GetMapping("/bling/debug/product/{id}")
     public void debugProduct(@PathVariable Long id) {
         blingService.debugInspectBlingContract(id);
     }
}