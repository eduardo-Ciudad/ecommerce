package com.eduardo.ecomerce.controller;

import com.eduardo.ecomerce.domain.product.Brand;
import com.eduardo.ecomerce.domain.product.SeasonalCollection;
import com.eduardo.ecomerce.domain.productvariant.SizeRange;
import com.eduardo.ecomerce.dto.input.product.ProductInput;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.product.ProductComplementOutput;
import com.eduardo.ecomerce.dto.output.product.ProductOutput;
import com.eduardo.ecomerce.service.ProductComplementService;
import com.eduardo.ecomerce.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/products")
@RequiredArgsConstructor
@Tag(name = "Produtos", description = "Endpoints para gerenciamento de produtos")
public class ProductController {

    private final ProductService productService;
    private final ProductComplementService productComplementService;

    @PostMapping
    @Operation(summary = "Criar produto", description = "Cria um novo produto. Requer perfil ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Produto criado com sucesso"),
            @ApiResponse(responseCode = "403", description = "Sem permissão para criar produto"),
            @ApiResponse(responseCode = "422", description = "Erro de regra de negócio")
    })
    public ResponseEntity<ProductOutput> create(@RequestBody @Valid ProductInput input) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productService.create(input));
    }

    @GetMapping("/by-bling-id/{blingProductId}")
    @Operation(summary = "Buscar produto por ID do Bling", description = "Retorna os dados de um produto a partir do seu identificador no Bling — útil para resolver o UUID interno, que difere entre ambientes")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Produto encontrado"),
            @ApiResponse(responseCode = "404", description = "Produto não encontrado")
    })
    public ResponseEntity<ProductOutput> findByBlingProductId(@PathVariable Long blingProductId) {
        return ResponseEntity.ok(productService.findByBlingProductId(blingProductId));
    }

    @GetMapping
    @Operation(summary = "Listar produtos ativos", description = "Retorna a lista paginada de produtos ativos cadastrados, com filtros opcionais de categoria, marca, faixa de tamanho, tamanhos específicos (sizes=4&sizes=6), coleção sazonal (ex.: collection=natal) e preço máximo (maxPrice)")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Página retornada com sucesso")
    })
    public ResponseEntity<PageResponse<ProductOutput>> findAll(
            @PageableDefault(size = 20) Pageable pageable,
            @RequestParam(name = "includeWithoutImage", defaultValue = "false") boolean includeWithoutImage,
            @RequestParam(name = "includeOutOfStock", defaultValue = "false") boolean includeOutOfStock,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String sizeRange,
            @RequestParam(required = false) List<String> sizes,
            @RequestParam(required = false) String collection,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) BigDecimal maxPrice) {
        return ResponseEntity.ok(productService.findAllActive(pageable, includeWithoutImage, includeOutOfStock, categoryId, Brand.fromParam(brand), SizeRange.fromParam(sizeRange), sizes, SeasonalCollection.fromParam(collection), q, maxPrice));
    }

    @GetMapping("/sizes")
    @Operation(summary = "Listar tamanhos disponíveis", description = "Retorna os tamanhos que têm estoque em produtos visíveis na loja, na ordem da grade (bebê, números, letras)")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Lista retornada com sucesso")
    })
    public ResponseEntity<List<String>> findAvailableSizes() {
        return ResponseEntity.ok(productService.findAvailableSizes());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Buscar produto por ID", description = "Retorna os dados de um produto específico pelo seu ID")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Produto encontrado"),
            @ApiResponse(responseCode = "404", description = "Produto não encontrado")
    })
    public ResponseEntity<ProductOutput> findById(@PathVariable UUID id) {
        return ResponseEntity.ok(productService.findById(id));
    }

    @GetMapping("/{id}/complement")
    @Operation(summary = "Peça do Comprar junto", description = "Sugere uma peça de categoria complementar com cor que combina com a escolhida")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Peça sugerida"),
            @ApiResponse(responseCode = "204", description = "Nenhuma peça combina"),
            @ApiResponse(responseCode = "404", description = "Produto não encontrado")
    })
    public ResponseEntity<ProductComplementOutput> findComplement(@PathVariable UUID id,
                                                                  @RequestParam(required = false) String color,
                                                                  @RequestParam(required = false) String size) {
        return productComplementService.findComplement(id, color, size)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Atualizar produto", description = "Atualiza os dados de um produto existente. Requer perfil ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Produto atualizado com sucesso"),
            @ApiResponse(responseCode = "403", description = "Sem permissão para atualizar produto"),
            @ApiResponse(responseCode = "404", description = "Produto não encontrado")
    })
    public ResponseEntity<ProductOutput> update(@PathVariable UUID id, @RequestBody @Valid ProductInput input) {
        return ResponseEntity.ok(productService.update(id, input));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Desativar produto", description = "Realiza soft delete do produto, marcando-o como inativo. Requer perfil ADMIN.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Produto desativado com sucesso"),
            @ApiResponse(responseCode = "403", description = "Sem permissão para desativar produto"),
            @ApiResponse(responseCode = "404", description = "Produto não encontrado")
    })
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        productService.delete(id);
        return ResponseEntity.noContent().build();
    }



    @Operation(summary = "Upload de imagem do produto", description = "Faz upload de uma imagem (JPEG, PNG ou WebP, máx 5MB) e associa ao produto")
    @ApiResponse(responseCode = "200", description = "Imagem enviada com sucesso")
    @ApiResponse(responseCode = "404", description = "Produto não encontrado")
    @ApiResponse(responseCode = "400", description = "Arquivo inválido (tipo não permitido, vazio ou acima de 5MB)")
    @PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, String>> uploadImage(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file) {

        String imageUrl = productService.uploadImage(id, file);

        return ResponseEntity.ok(Map.of("imageUrl", imageUrl));
    }
}
