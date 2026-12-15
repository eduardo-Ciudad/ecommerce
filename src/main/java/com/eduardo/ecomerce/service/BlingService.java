package com.eduardo.ecomerce.service;

import com.eduardo.ecomerce.service.bling.SyncProgressListener;
import com.eduardo.ecomerce.service.bling.SyncProgressListener.ItemKind;
import com.eduardo.ecomerce.service.bling.SyncProgressListener.ItemOutcome;
import com.eduardo.ecomerce.domain.blingtoken.BlingToken;
import com.eduardo.ecomerce.domain.blingtoken.BlingTokenRepository;
import com.eduardo.ecomerce.domain.category.Category;
import com.eduardo.ecomerce.domain.category.CategoryRepository;
import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.product.ProductRepository;
import com.eduardo.ecomerce.domain.productimage.ImageSource;
import com.eduardo.ecomerce.domain.productimage.ProductImage;
import com.eduardo.ecomerce.domain.productimage.ProductImageRepository;
import com.eduardo.ecomerce.domain.productspecification.ProductSpecification;
import com.eduardo.ecomerce.domain.productspecification.ProductSpecificationRepository;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.productvariant.ProductVariantRepository;
import com.eduardo.ecomerce.dto.output.bling.ProductResyncResult;
import com.eduardo.ecomerce.dto.output.bling.SyncProductsResult;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.infra.exception.ResourceNotFoundException;
import com.eduardo.ecomerce.infra.bling.BlingClient;
import com.eduardo.ecomerce.infra.bling.BlingIntegrationException;
import com.eduardo.ecomerce.infra.bling.BlingUnauthorizedException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import java.util.Locale;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class BlingService {

    private static final int CATEGORIES_PAGE_LIMIT = 100;
    private static final int MAX_PAGES_SAFETY_LIMIT = 500;
    private static final int MAX_SIZE_LENGTH = 100;
    private static final int MAX_SPECIFICATION_NAME_LENGTH = 150;
    private static final int MAX_SPECIFICATION_VALUE_LENGTH = 500;

    private final ProductImageRepository productImageRepository;
    private final ProductSpecificationRepository productSpecificationRepository;
    private final BlingImageSyncService blingImageSyncService;
    private final BlingTokenRepository blingTokenRepository;
    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final BlingClient blingClient;
    private final String authorizeUrl;
    private final String clientId;

    private final TransactionTemplate transactionTemplate;

    private final Cache<String, Boolean> pendingStates = Caffeine.newBuilder()
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .maximumSize(100)
            .build();



    public BlingService(
            BlingTokenRepository blingTokenRepository,
            CategoryRepository categoryRepository,
            ProductRepository productRepository,
            ProductVariantRepository productVariantRepository,
            ProductImageRepository productImageRepository,
            ProductSpecificationRepository productSpecificationRepository,
            BlingImageSyncService blingImageSyncService,
            BlingClient blingClient,
            PlatformTransactionManager transactionManager,
            @Value("${bling.authorize-url}") String authorizeUrl,
            @Value("${bling.client-id}") String clientId
    ) {
        this.blingTokenRepository = blingTokenRepository;
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.productVariantRepository = productVariantRepository;
        this.productImageRepository = productImageRepository;
        this.productSpecificationRepository = productSpecificationRepository;
        this.blingImageSyncService = blingImageSyncService;
        this.blingClient = blingClient;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.authorizeUrl = authorizeUrl;
        this.clientId = clientId;
    }


    public String buildAuthorizationUrl() {
        String state = UUID.randomUUID().toString();
        pendingStates.put(state, Boolean.TRUE);

        return UriComponentsBuilder.fromHttpUrl(authorizeUrl)
                .queryParam("response_type", "code")
                .queryParam("client_id", clientId)
                .queryParam("state", state)
                .build()
                .toUriString();
    }

    public void validateState(String state) {
        Boolean pending = pendingStates.getIfPresent(state);
        if (pending == null) {
            throw new BlingIntegrationException("State inválido ou expirado no callback OAuth do Bling", null);
        }
        pendingStates.invalidate(state);
    }

    @Transactional
    public void handleAuthorizationCode(String code) {
        JsonNode response = blingClient.exchangeCodeForToken(code);
        saveToken(response);
        log.info("Token do Bling obtido via authorization_code");
    }

    @Transactional
    public synchronized String getValidAccessToken() {
        BlingToken token = blingTokenRepository.findFirstByOrderByUpdatedAtDesc()
                .orElseThrow(() -> new BlingIntegrationException(
                        "Nenhum token do Bling encontrado — autorização ainda não foi realizada", null));

        if (token.isExpired()) {
            log.info("Access token do Bling expirado, renovando via refresh_token");
            JsonNode response = blingClient.refreshAccessToken(token.getRefreshToken());
            token = saveToken(response);
        }

        return token.getAccessToken();
    }

    private synchronized String forceRefreshAccessToken() {
        BlingToken token = blingTokenRepository.findFirstByOrderByUpdatedAtDesc()
                .orElseThrow(() -> new BlingIntegrationException(
                        "Nenhum token do Bling encontrado — autorização ainda não foi realizada", null));

        log.info("Renovando access token do Bling após 401 recebido da API");
        JsonNode response = blingClient.refreshAccessToken(token.getRefreshToken());
        return saveToken(response).getAccessToken();
    }

    /** Executa uma chamada ao Bling com token válido; em 401 renova o token e tenta 1 vez de novo. */
    public JsonNode callBling(Function<String, JsonNode> apiCall) {
        return callWithRetry(new AtomicReference<>(getValidAccessToken()), apiCall);
    }

    private JsonNode callWithRetry(AtomicReference<String> tokenRef, Function<String, JsonNode> apiCall) {
        try {
            return apiCall.apply(tokenRef.get());
        } catch (BlingUnauthorizedException e) {
            String newToken = forceRefreshAccessToken();
            tokenRef.set(newToken);
            return apiCall.apply(newToken);
        }
    }


    public int syncCategories() {
        AtomicReference<String> tokenRef = new AtomicReference<>(getValidAccessToken());
        int page = 1;
        List<JsonNode> categoryNodes = new ArrayList<>();

        while (page <= MAX_PAGES_SAFETY_LIMIT) {
            int currentPage = page;
            JsonNode response = callWithRetry(tokenRef, token -> blingClient.getCategories(token, currentPage, CATEGORIES_PAGE_LIMIT));
            JsonNode data = response.get("data");

            if (data == null || !data.isArray() || data.isEmpty()) {
                break;
            }

            for (JsonNode categoryNode : data) {
                categoryNodes.add(categoryNode);
            }

            page++;
        }

        Map<Long, Category> categoriesByBlingId = new HashMap<>();
        transactionTemplate.execute(status -> {
            for (JsonNode categoryNode : categoryNodes) {
                Category category = upsertCategory(categoryNode);
                if (category != null) categoriesByBlingId.put(category.getBlingCategoryId(), category);
            }
            for (JsonNode categoryNode : categoryNodes) {
                resolveCategoryParent(categoryNode, categoriesByBlingId);
            }
            return null;
        });



        log.info("Sincronização de categorias do Bling concluída: {} categorias processadas", categoryNodes.size());
        return categoryNodes.size();
    }

    private Category upsertCategory(JsonNode categoryNode) {
        Long blingCategoryId = categoryNode.path("id").asLong();
        String descricao = categoryNode.path("descricao").asText();

        Optional<Category> byBlingId = categoryRepository.findByBlingCategoryId(blingCategoryId);

        if (byBlingId.isPresent()) {
            Category category = byBlingId.get();
            category.setName(descricao);
            return categoryRepository.save(category);
        }

        Optional<Category> byName = categoryRepository.findByName(descricao);

        if (byName.isPresent()) {
            Category category = byName.get();
            if (category.getBlingCategoryId() != null && !category.getBlingCategoryId().equals(blingCategoryId)) {
                log.error(
                        "Conflito de categoria: nome '{}' já está vinculado a blingCategoryId={}, "
                                + "mas o Bling está enviando blingCategoryId={} para o mesmo nome — pulando",
                        descricao, category.getBlingCategoryId(), blingCategoryId
                );
                return null;
            }

            category.setBlingCategoryId(blingCategoryId);
            return categoryRepository.save(category);
        }

        Category category = new Category();
        category.setBlingCategoryId(blingCategoryId);
        category.setName(descricao);
        return categoryRepository.save(category);
    }

    private void resolveCategoryParent(JsonNode categoryNode, Map<Long, Category> categoriesByBlingId) {
        long categoryBlingId = categoryNode.path("id").asLong();
        Category category = categoriesByBlingId.get(categoryBlingId);

        if (category == null) {
            return;
        }

        JsonNode parentIdNode = categoryNode.path("categoriaPai").path("id");

        if (parentIdNode.isMissingNode() || parentIdNode.isNull()) {
            category.setParent(null);
            categoryRepository.save(category);
            return;
        }

        long parentBlingId = parentIdNode.asLong();
        Category parent = categoriesByBlingId.get(parentBlingId);

        if (parent == null) {
            log.warn(
                    "Categoria-pai do Bling não encontrada: categoria={}, pai={}",
                    categoryBlingId, parentBlingId
            );
            category.setParent(null);
        } else {
            category.setParent(parent);
        }

        categoryRepository.save(category);
    }


    public SyncProductsResult syncProducts() {
        return syncProducts(MAX_PAGES_SAFETY_LIMIT, true, SyncProgressListener.NOOP);
    }

    public SyncProductsResult syncProducts(int maxPages) {
        return syncProducts(maxPages, maxPages >= MAX_PAGES_SAFETY_LIMIT, SyncProgressListener.NOOP);
    }

    /** Sync completo (todas as páginas + reconcile) avisando o progresso item a item. */
    public SyncProductsResult syncProducts(SyncProgressListener listener) {
        return syncProducts(MAX_PAGES_SAFETY_LIMIT, true, listener);
    }


    private SyncProductsResult syncProducts(int maxPages, boolean reconcile, SyncProgressListener listener) {
        AtomicReference<String> tokenRef = new AtomicReference<>(getValidAccessToken());

        List<ProductListItem> allItems = fetchAllProductListItems(tokenRef, maxPages);
        ClassifiedListItems classified = classifyListItems(allItems);
        listener.onTotal(classified.variantItems().size() + classified.standaloneItems().size());

        MediaSyncState mediaState = new MediaSyncState();
        int variantsSynced = 0;
        int variantsSkipped = 0;

        for (ProductListItem item : classified.variantItems()) {
            ItemOutcome outcome;
            try {
                boolean synced = upsertProductFromVariation(tokenRef, item, classified.parentNames(), mediaState);
                outcome = synced ? ItemOutcome.SYNCED : ItemOutcome.SKIPPED;
            } catch (Exception e) {
                log.error("Falha ao sincronizar variação do Bling (id={})", item.id(), e);
                outcome = ItemOutcome.FAILED;
            }
            if (outcome == ItemOutcome.SYNCED) {
                variantsSynced++;
            } else {
                variantsSkipped++;
            }
            listener.onItem(item.id(), item.nome(), ItemKind.VARIANT, outcome);
        }

        int standaloneSynced = 0;
        int standaloneSkipped = 0;

        for (ProductListItem item : classified.standaloneItems()) {
            ItemOutcome outcome;
            try {
                boolean synced = upsertProductSimples(tokenRef, item);
                outcome = synced ? ItemOutcome.SYNCED : ItemOutcome.SKIPPED;
            } catch (Exception e) {
                log.error("Falha ao sincronizar produto simples do Bling (id={})", item.id(), e);
                outcome = ItemOutcome.FAILED;
            }
            if (outcome == ItemOutcome.SYNCED) {
                standaloneSynced++;
            } else {
                standaloneSkipped++;
            }
            listener.onItem(item.id(), item.nome(), ItemKind.STANDALONE, outcome);
        }

        if (reconcile) {
            listener.onReconciling();
            int deactivated = reconcileRemovedProducts(classified);
            listener.onDeactivated(deactivated);
        }

        refreshAllMinPrices();

        SyncProductsResult result = new SyncProductsResult(
                classified.parentNames().size(),
                variantsSynced,
                variantsSkipped,
                standaloneSynced,
                standaloneSkipped
        );

        log.info(
                "Sincronização de produtos do Bling concluída: ...",
                result.parentProductsFound(), result.variantsSynced(), result.variantsSkipped(),
                result.standaloneSynced(), result.standaloneSkipped()
        );

        return result;
    }

    /**
     * Ressincroniza um único produto com o Bling (botão do admin).
     * Usa só o detalhe do produto pai: em data.variacoes o Bling já manda o detalhe completo de cada
     * variação (estoque, GTIN, categoria, imagens, cor/tamanho), então é 1 chamada por produto.
     * Nunca lista o catálogo nem desativa produtos; só zera o estoque das variantes deste produto
     * que não vieram mais do Bling.
     */
    public ProductResyncResult resyncProduct(UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado"));

        Long blingProductId = product.getBlingProductId();
        if (blingProductId == null) {
            throw new BusinessException("Produto não está vinculado a um produto do Bling");
        }

        AtomicReference<String> tokenRef = new AtomicReference<>(getValidAccessToken());
        JsonNode detail = fetchProductDetailOrNotFound(tokenRef, blingProductId);
        return resyncFromDetail(tokenRef, blingProductId, detail, productId);
    }

    /**
     * Sincroniza um produto pelo ID do Bling, inclusive produto que ainda não existe no site.
     * Se o ID for de uma variação, sincroniza o produto pai inteiro.
     * Sem a categoria no site o produto não é criado: o resultado volta com productId nulo.
     */
    public ProductResyncResult resyncProductByBlingId(Long blingProductId) {
        AtomicReference<String> tokenRef = new AtomicReference<>(getValidAccessToken());
        JsonNode detail = fetchProductDetailOrNotFound(tokenRef, blingProductId);

        Long parentId = parentIdOfVariation(detail.path("data"));
        if (parentId != null && !parentId.equals(blingProductId)) {
            log.info("ID do Bling {} é de uma variação; sincronizando o produto pai {}", blingProductId, parentId);
            return resyncFromDetail(tokenRef, parentId, fetchProductDetailOrNotFound(tokenRef, parentId), null);
        }
        return resyncFromDetail(tokenRef, blingProductId, detail, null);
    }

    private static Long parentIdOfVariation(JsonNode data) {
        if ("V".equals(data.path("formato").asText())) {
            return null;
        }
        JsonNode parentId = data.path("variacao").path("produtoPai").path("id");
        return parentId.canConvertToLong() && parentId.asLong() != 0 ? parentId.asLong() : null;
    }

    /** knownProductId nulo: o produto pode ter sido criado agora, então o id é buscado depois do upsert. */
    private ProductResyncResult resyncFromDetail(AtomicReference<String> tokenRef, Long blingProductId,
                                                 JsonNode detail, UUID knownProductId) {
        JsonNode data = detail.path("data");

        if (!"V".equals(data.path("formato").asText())) {
            ProductListItem item = new ProductListItem(
                    blingProductId,
                    data.path("nome").asText(),
                    data.path("codigo").asText(),
                    new BigDecimal(data.path("preco").asText("0")),
                    null,
                    data.path("formato").asText("")
            );
            boolean synced = upsertProductSimples(tokenRef, item);
            UUID productId = knownProductId != null ? knownProductId : findProductIdByBlingId(blingProductId);
            if (productId != null) {
                refreshMinPrice(productId);
            }
            return new ProductResyncResult(productId, item.nome(), synced ? 1 : 0, synced ? 0 : 1, 0, 0);
        }

        String parentNome = data.path("nome").asText();
        JsonNode variationNodes = data.path("variacoes");
        if (!variationNodes.isArray() || variationNodes.isEmpty()) {
            log.warn("Produto pai do Bling sem variações no detalhe (blingProductId={}), nada a ressincronizar", blingProductId);
            UUID productId = knownProductId != null ? knownProductId : findProductIdByBlingId(blingProductId);
            return new ProductResyncResult(productId, parentNome, 0, 0, 0, 0);
        }

        MediaSyncState mediaState = new MediaSyncState();
        Map<Long, String> parentNames = Map.of(blingProductId, parentNome);
        Set<Long> listedVariationIds = new HashSet<>();
        int synced = 0;
        int skipped = 0;
        int failed = 0;

        for (JsonNode variationNode : variationNodes) {
            ProductListItem item = new ProductListItem(
                    variationNode.path("id").asLong(),
                    variationNode.path("nome").asText(),
                    variationNode.path("codigo").asText(),
                    new BigDecimal(variationNode.path("preco").asText("0")),
                    blingProductId,
                    variationNode.path("formato").asText("")
            );
            listedVariationIds.add(item.id());

            ObjectNode variationDetail = JsonNodeFactory.instance.objectNode();
            variationDetail.set("data", variationNode);

            try {
                if (upsertVariationFromDetail(item, variationDetail, parentNames, mediaState)) {
                    synced++;
                } else {
                    skipped++;
                }
            } catch (Exception e) {
                log.error("Falha ao ressincronizar variação do Bling (id={}, blingProductId={})", item.id(), blingProductId, e);
                failed++;
            }
        }

        UUID productId = knownProductId != null ? knownProductId : findProductIdByBlingId(blingProductId);
        if (productId == null) {
            log.warn("Produto do Bling {} não foi criado no site (nenhuma variação sincronizada, "
                    + "provavelmente categoria ainda não sincronizada)", blingProductId);
            return new ProductResyncResult(null, parentNome, synced, skipped, failed, 0);
        }

        // usa todas as variações listadas pelo Bling (não só as que deram certo) pra não zerar estoque por falha de rede
        Integer zeroed = transactionTemplate.execute(status ->
                productVariantRepository.zeroStockOfVariantsMissingFromBling(productId, listedVariationIds));
        int variantsZeroed = zeroed == null ? 0 : zeroed;
        if (variantsZeroed > 0) {
            log.info("{} variante(s) do produto {} com estoque zerado por não virem mais do Bling", variantsZeroed, productId);
        }

        refreshMinPrice(productId);
        return new ProductResyncResult(productId, parentNome, synced, skipped, failed, variantsZeroed);
    }

    private UUID findProductIdByBlingId(Long blingProductId) {
        return productRepository.findByBlingProductId(blingProductId).map(Product::getId).orElse(null);
    }

    // falha aqui não desfaz o sync: o min_price se corrige no próximo sync
    private void refreshAllMinPrices() {
        try {
            Integer updated = transactionTemplate.execute(status -> productRepository.refreshAllMinPrices());
            log.info("Preço mínimo recalculado para {} produto(s)", updated);
        } catch (Exception e) {
            log.error("Falha ao recalcular o preço mínimo dos produtos após o sync", e);
        }
    }

    private void refreshMinPrice(UUID productId) {
        try {
            transactionTemplate.execute(status -> productRepository.refreshMinPrice(productId));
        } catch (Exception e) {
            log.error("Falha ao recalcular o preço mínimo do produto {}", productId, e);
        }
    }

    private JsonNode fetchProductDetailOrNotFound(AtomicReference<String> tokenRef, Long blingProductId) {
        try {
            return callWithRetry(tokenRef, token -> blingClient.getProductById(token, blingProductId));
        } catch (BlingIntegrationException e) {
            if (Integer.valueOf(404).equals(e.getHttpStatus())) {
                throw new ResourceNotFoundException("Produto não encontrado no Bling (id=" + blingProductId + ")");
            }
            throw e;
        }
    }

    private int reconcileRemovedProducts(ClassifiedListItems classified) {
        Set<Long> seenBlingProductIds = new HashSet<>(classified.parentNames().keySet());
        classified.standaloneItems().forEach(item -> seenBlingProductIds.add(item.id()));

        if (seenBlingProductIds.isEmpty()) {
            log.warn("Reconciliação de produtos removidos abortada: sync não retornou nenhum produto (possível falha na listagem do Bling) — evitando desativar o catálogo inteiro por segurança");
            return 0;
        }

        int deactivated = transactionTemplate.execute(status -> productRepository.deactivateMissingFromBling(seenBlingProductIds));
        if (deactivated > 0) {
            log.info("{} produto(s) desativado(s) por não aparecerem mais na listagem do Bling", deactivated);
        }
        return deactivated;
    }

    private List<ProductListItem> fetchAllProductListItems(AtomicReference<String> tokenRef, int maxPages) {
        List<ProductListItem> items = new ArrayList<>();
        int page = 1;
        int lastPage = Math.min(maxPages, MAX_PAGES_SAFETY_LIMIT);

        while (page <= lastPage) {
            int currentPage = page;
            JsonNode response = callWithRetry(tokenRef, token -> blingClient.listProducts(token, currentPage));
            JsonNode data = response.get("data");

            if (data == null || !data.isArray() || data.isEmpty()) {
                break;
            }

            for (JsonNode itemNode : data) {
                items.add(parseListItem(itemNode));
            }

            page++;
        }

        return items;
    }

    private ProductListItem parseListItem(JsonNode node) {
        JsonNode idProdutoPaiNode = node.path("idProdutoPai");
        Long idProdutoPai = idProdutoPaiNode.isMissingNode() || idProdutoPaiNode.isNull()
                ? null
                : idProdutoPaiNode.asLong();

        return new ProductListItem(
                node.get("id").asLong(),
                node.get("nome").asText(),
                node.get("codigo").asText(),
                new BigDecimal(node.path("preco").asText("0")),
                idProdutoPai,
                node.path("formato").asText("")
        );
    }

    private ClassifiedListItems classifyListItems(List<ProductListItem> items) {
        Map<Long, String> parentNames = new HashMap<>();
        List<ProductListItem> variantItems = new ArrayList<>();
        List<ProductListItem> standaloneItems = new ArrayList<>();

        for (ProductListItem item : items) {
            if (item.idProdutoPai() != null) {
                variantItems.add(item);
            } else if ("V".equals(item.formato())) {
                parentNames.put(item.id(), item.nome());
            } else {
                standaloneItems.add(item);
            }
        }

        return new ClassifiedListItems(parentNames, variantItems, standaloneItems);
    }

    /**
     * @return true se a variação foi sincronizada; false se foi pulada
     * (categoria ausente, produto pai não encontrado na listagem, ou
     * conflito de categoria com o produto pai já existente).
     */

    private boolean upsertProductFromVariation(
            AtomicReference<String> tokenRef,
            ProductListItem item,
            Map<Long, String> parentNames,
            MediaSyncState mediaState
    ) {
        JsonNode detail = callWithRetry(tokenRef, token -> blingClient.getProductById(token, item.id()));
        return upsertVariationFromDetail(item, detail, parentNames, mediaState);
    }

    /**
     * Grava a variação a partir do detalhe já obtido do Bling (formato {"data": {...}}).
     * Usado pelo sync completo (detalhe buscado por variação) e pela ressincronização de um produto
     * (detalhe embutido em data.variacoes do produto pai).
     */
    private boolean upsertVariationFromDetail(
            ProductListItem item,
            JsonNode detail,
            Map<Long, String> parentNames,
            MediaSyncState mediaState
    ) {
        Long blingCategoryId = extractCategoryId(detail);
        Integer stock = extractStock(detail);
        String gtin = extractGtin(detail);
        VariationAttributes attributes = extractVariationAttributes(detail);
        String description = extractDescription(detail);

        if (blingCategoryId == null) {
            log.error("Variação do Bling sem categoria.id (blingVariationId={}), pulando", item.id());
            return false;
        }

        String parentNome = parentNames.get(item.idProdutoPai());
        if (parentNome == null) {
            log.warn(
                    "Variação do Bling (id={}) referencia idProdutoPai={} não encontrado entre os produtos pai da listagem, pulando",
                    item.id(), item.idProdutoPai()
            );
            return false;
        }

        Category category = categoryRepository.findByBlingCategoryId(blingCategoryId).orElse(null);
        if (category == null) {
            log.error(
                    "Categoria do Bling não encontrada localmente (blingCategoryId={}) para variação id={} "
                            + "— rode syncCategories antes de syncProducts",
                    blingCategoryId, item.id()
            );
            return false;
        }

        Long parentId = item.idProdutoPai();
        String color = attributes.color();

        // tudo fora da transação: decidir o que é novo + baixar/subir pro R2
        boolean resetMedia = mediaState.needsReset(parentId);
        List<ExtractedImage> newImages = mediaState.filterNew(parentId, color, extractImages(detail));
        int firstDisplayOrder = mediaState.nextDisplayOrder(parentId);
        List<BlingImageSyncService.UploadedImage> uploadedImages =
                uploadImagesFor(parentId, color, newImages, firstDisplayOrder);

        boolean synced = Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            Product product = resolveParentProduct(parentId, item.id(), parentNome, category, description);
            if (product == null) {
                return false;
            }

            if (resetMedia) {
                resetProductMedia(product, detail);
            }
            appendProductImages(product, uploadedImages, color);

            upsertVariant(product, item.id(), item.sku(), item.price(), stock,
                    attributes.size(), color, gtin);
            return true;
        }));

        // só marca como "feito" depois que a transação deu certo
        if (synced) {
            mediaState.commit(parentId, color, newImages);
        }
        return synced;
    }

    private boolean upsertProductSimples(AtomicReference<String> tokenRef, ProductListItem item) {
        JsonNode detail = callWithRetry(tokenRef, token -> blingClient.getProductById(token, item.id()));

        Long blingCategoryId = extractCategoryId(detail);
        Integer stock = extractStock(detail);
        String gtin = extractGtin(detail);
        String description = extractDescription(detail);

        if (blingCategoryId == null) {
            log.error("Produto simples do Bling sem categoria.id (blingProductId={}), pulando", item.id());
            return false;
        }

        Category category = categoryRepository.findByBlingCategoryId(blingCategoryId).orElse(null);
        if (category == null) {
            log.error(
                    "Categoria do Bling não encontrada localmente (blingCategoryId={}) para produto simples id={} "
                            + "— rode syncCategories antes de syncProducts",
                    blingCategoryId, item.id()
            );
            return false;
        }

        List<BlingImageSyncService.UploadedImage> uploadedImages =
                uploadImagesFor(item.id(), null, extractImages(detail), 0);

        return Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            Product product = productRepository.findByBlingProductId(item.id()).orElseGet(Product::new);
            product.setBlingProductId(item.id());
            product.setName(item.nome());
            product.setCategory(category);
            product.setActive(true);
            if (description != null) {
                product.setDescription(description);
            }
            product = productRepository.save(product);

            resetProductMedia(product, detail);
            appendProductImages(product, uploadedImages, null);

            upsertVariant(product, null, item.sku(), item.price(), stock, null, null, gtin);
            return true;
        }));
    }

    /** Roda uma vez por produto por sync: limpa imagens BLING, capa e refaz as especificações. */
    private void resetProductMedia(Product product, JsonNode detail) {
        productImageRepository.deleteByProductIdAndSource(product.getId(), ImageSource.BLING);
        product.setImageUrl(null);

        List<ExtractedSpecification> specifications = extractSpecifications(detail);
        productSpecificationRepository.deleteByProductId(product.getId());

        for (ExtractedSpecification specification : specifications) {
            ProductSpecification productSpecification = new ProductSpecification();
            productSpecification.setProduct(product);
            productSpecification.setName(specification.name());
            productSpecification.setValue(specification.value());
            productSpecification.setDisplayOrder(specification.displayOrder());
            productSpecificationRepository.save(productSpecification);
        }
    }

    /** Roda a cada variação: acrescenta as imagens novas daquela cor (sem apagar as das outras cores). */
    private void appendProductImages(Product product, List<BlingImageSyncService.UploadedImage> uploadedImages, String color) {
        for (BlingImageSyncService.UploadedImage image : uploadedImages) {
            ProductImage productImage = new ProductImage();
            productImage.setProduct(product);
            productImage.setUrl(image.url());
            productImage.setThumbnailUrl(image.thumbnailUrl());
            productImage.setColor(color);
            productImage.setSource(ImageSource.BLING);
            productImage.setDisplayOrder(image.displayOrder());
            productImageRepository.save(productImage);
        }

        if (product.getImageUrl() == null && !uploadedImages.isEmpty()) {
            product.setImageUrl(uploadedImages.get(0).url());
        }
    }


    private Product resolveParentProduct(Long blingProductId, Long blingVariationId, String nome, Category category, String description) {
        Optional<Product> existing = productRepository.findByBlingProductId(blingProductId);

        if (existing.isEmpty()) {
            Product product = new Product();
            product.setBlingProductId(blingProductId);
            product.setName(nome);
            product.setCategory(category);
            if (description != null) {
                product.setDescription(description);
            }
            return productRepository.save(product);
        }

        Product product = existing.get();
        product.setActive(true);
        product.setName(nome);

        Long currentCategoryId = product.getCategory() != null
                ? product.getCategory().getBlingCategoryId()
                : null;

        if (currentCategoryId != null && !currentCategoryId.equals(category.getBlingCategoryId())) {
            log.warn(
                    "Categoria alterada no Bling: blingProductId={}, blingVariationId={}, categoria atual={}, "
                            + "nova categoria={} — atualizando (Bling é a fonte da verdade)",
                    blingProductId, blingVariationId, currentCategoryId, category.getBlingCategoryId()
            );
            product.setCategory(category);
        }

        if (description != null) {
            product.setDescription(description);
        }

        return product;
    }


    private void upsertVariant(Product product, Long blingVariationId, String sku, BigDecimal price,
                               Integer stock, String size, String color, String gtin) {
        ProductVariant variant = findExistingVariant(blingVariationId, sku)
                .orElseGet(ProductVariant::new);

        variant.setProduct(product);
        variant.setBlingVariationId(blingVariationId);
        variant.setSku(sku);
        variant.setPrice(price);
        variant.setStock(stock);
        variant.setSize(size);
        variant.setColor(color);
        variant.setGtin(gtin);

        productVariantRepository.save(variant);
    }

    private Optional<ProductVariant> findExistingVariant(Long blingVariationId, String sku) {
        if (blingVariationId != null) {
            Optional<ProductVariant> byVariationId = productVariantRepository.findByBlingVariationId(blingVariationId);
            if (byVariationId.isPresent()) {
                return byVariationId;
            }
        }
        return productVariantRepository.findBySku(sku);
    }

    private Long extractCategoryId(JsonNode detail) {
        JsonNode categoria = detail.path("data").path("categoria");
        JsonNode id = categoria.path("id");
        return id.isMissingNode() || id.isNull() ? null : id.asLong();
    }

    private Integer extractStock(JsonNode detail) {
        JsonNode saldo = detail.path("data").path("estoque").path("saldoVirtualTotal");
        return saldo.isMissingNode() || saldo.isNull() ? 0 : saldo.asInt(0);
    }


    private String extractSize(JsonNode detail) {
        JsonNode nome = detail.path("data").path("variacao").path("nome");
        if (nome.isMissingNode() || nome.isNull()) {
            return null;
        }

        String raw = nome.asText(); // ex: "tamanho:10", "Cor:Cinza;Tamanho:4"
        int tamanhoIndex = raw.toLowerCase(Locale.ROOT).indexOf("tamanho:");
        if (tamanhoIndex < 0) {
            return null;
        }

        String afterTamanho = raw.substring(tamanhoIndex + "tamanho:".length());
        int semicolonIndex = afterTamanho.indexOf(';');
        String size = (semicolonIndex >= 0 ? afterTamanho.substring(0, semicolonIndex) : afterTamanho).trim();

        if (size.isBlank()) {
            return null;
        }

        if (size.length() > MAX_SIZE_LENGTH) {
            log.warn("Valor de tamanho excede {} caracteres, truncando: \"{}\"", MAX_SIZE_LENGTH, size);
            return size.substring(0, MAX_SIZE_LENGTH);
        }

        return size;
    }    private VariationAttributes extractVariationAttributes(JsonNode detail) {
        JsonNode nome = detail.path("data").path("variacao").path("nome");
        if (nome.isMissingNode() || nome.isNull() || nome.asText().isBlank()) {
            return VariationAttributes.EMPTY;
        }

        String raw = nome.asText(); // ex: "tamanho:10", "Cor:Cinza;Tamanho:4"
        Map<String, String> attributes = parseVariationName(raw);

        String size = limitLength(attributes.get("tamanho"), "tamanho");
        String color = limitLength(resolveColor(attributes), "cor");

        if (size == null && color == null) {
            log.warn("Variação do Bling sem atributo de tamanho ou cor reconhecido: \"{}\"", raw);
        }

        return new VariationAttributes(size, color);
    }


    private String resolveColor(Map<String, String> attributes) {
        String color = attributes.get("cor");
        String print = attributes.get("estampa");

        if (color != null && print != null) {
            return color + " / " + print;
        }
        return color != null ? color : print;
    }

    private Map<String, String> parseVariationName(String raw) {
        Map<String, String> attributes = new HashMap<>();

        for (String segment : raw.split(";")) {
            int colonIndex = segment.indexOf(':');
            if (colonIndex < 0) {
                continue;
            }

            String key = normalizeAttributeKey(segment.substring(0, colonIndex));
            String value = segment.substring(colonIndex + 1).trim();

            if (!key.isEmpty() && !value.isEmpty()) {
                attributes.putIfAbsent(key, value);
            }
        }

        return attributes;
    }

    private String normalizeAttributeKey(String key) {
        String withoutAccents = java.text.Normalizer.normalize(key.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return withoutAccents.toLowerCase(Locale.ROOT);
    }

    private String limitLength(String value, String attributeName) {
        if (value == null) {
            return null;
        }
        if (value.length() > MAX_SIZE_LENGTH) {
            log.warn("Valor de {} excede {} caracteres, truncando: \"{}\"", attributeName, MAX_SIZE_LENGTH, value);
            return value.substring(0, MAX_SIZE_LENGTH);
        }
        return value;
    }

    private BlingToken saveToken(JsonNode response) {
        BlingToken token = blingTokenRepository.findFirstByOrderByUpdatedAtDesc()
                .orElseGet(BlingToken::new);

        String accessToken = response.get("access_token").asText();
        String refreshToken = response.get("refresh_token").asText();
        int expiresInSeconds = response.get("expires_in").asInt();

        token.setAccessToken(accessToken);
        token.setRefreshToken(refreshToken);
        token.setExpiresAt(LocalDateTime.now().plusSeconds(expiresInSeconds));

        return blingTokenRepository.save(token);
    }

    private record ProductListItem(
            Long id,
            String nome,
            String sku,
            BigDecimal price,
            Long idProdutoPai,
            String formato
    ) {
    }

    private record ClassifiedListItems(
            Map<Long, String> parentNames,
            List<ProductListItem> variantItems,
            List<ProductListItem> standaloneItems
    ) {
    }

    private record ExtractedImage(String url, String thumbnailUrl, int displayOrder) {
    }

    /**
     * Estado das imagens durante UMA rodada de sync (nasce e morre dentro de syncProducts).
     * - needsReset: só a 1ª variação de cada pai limpa as imagens BLING antigas
     * - filterNew: descarta imagem que já entrou pra mesma cor (mesmo arquivo em tamanhos diferentes)
     * - nextDisplayOrder: ordem contínua por produto, entre todas as cores
     * Só é atualizado em commit(), depois da transação dar certo.
     */
    private static final class MediaSyncState {
        private final Set<Long> resetParents = new HashSet<>();
        private final Map<Long, Set<String>> importedImages = new HashMap<>();
        private final Map<Long, Integer> nextDisplayOrder = new HashMap<>();

        boolean needsReset(Long parentId) {
            return !resetParents.contains(parentId);
        }

        List<ExtractedImage> filterNew(Long parentId, String color, List<ExtractedImage> images) {
            Set<String> imported = importedImages.getOrDefault(parentId, Set.of());
            Set<String> seenInThisBatch = new HashSet<>();
            return images.stream()
                    .filter(img -> {
                        String key = imageKey(color, img.url());
                        return !imported.contains(key) && seenInThisBatch.add(key);
                    })
                    .toList();
        }

        int nextDisplayOrder(Long parentId) {
            return nextDisplayOrder.getOrDefault(parentId, 0);
        }

        void commit(Long parentId, String color, List<ExtractedImage> newImages) {
            resetParents.add(parentId);
            Set<String> keys = importedImages.computeIfAbsent(parentId, id -> new HashSet<>());
            newImages.forEach(img -> keys.add(imageKey(color, img.url())));
            nextDisplayOrder.merge(parentId, newImages.size(), Integer::sum);
        }

        /** Link do Bling é assinado (muda a query string), então compara só o caminho do arquivo. */
        private static String imageKey(String color, String url) {
            String normalizedColor = color == null ? "" : color.trim().toLowerCase(Locale.ROOT);
            int queryStart = url.indexOf('?');
            String path = queryStart >= 0 ? url.substring(0, queryStart) : url;
            return normalizedColor + "|" + path;
        }
    }

    private record ExtractedSpecification(String name, String value, int displayOrder) {
    }


    public void debugInspectBlingContract(Long sampleProductId) {
        String accessToken = getValidAccessToken();

        JsonNode listResponse = blingClient.listProducts(accessToken, 1);
        log.info("[DEBUG BLING] Listagem página 1 (bruto): {}", listResponse.toPrettyString());

        if (sampleProductId != null) {
            JsonNode detailResponse = blingClient.getProductById(accessToken, sampleProductId);
            log.info("[DEBUG BLING] Detalhe do produto {} (bruto): {}", sampleProductId, detailResponse.toPrettyString());
        }
    }


    private String extractDescription(JsonNode detail) {
        JsonNode data = detail.path("data");
        String curta = data.path("descricaoCurta").asText("");
        String fonte = !curta.isBlank() ? curta : data.path("descricaoComplementar").asText("");

        if (fonte.isBlank()) {
            return null;
        }

        String texto = Jsoup.parse(fonte).text().replace('\u00a0', ' ').trim();
        return texto.isBlank() ? null : texto;
    }


    private List<BlingImageSyncService.UploadedImage> uploadImagesFor(
            Long blingProductId, String color, List<ExtractedImage> images, int firstDisplayOrder) {
        if (images.isEmpty()) {
            return List.of();
        }

        List<BlingImageSyncService.SourceImage> sources = new ArrayList<>();
        for (int i = 0; i < images.size(); i++) {
            sources.add(new BlingImageSyncService.SourceImage(images.get(i).url(), firstDisplayOrder + i));
        }

        return blingImageSyncService.syncImages(blingProductId, color, sources);
    }


    private List<ExtractedImage> extractImages(JsonNode detail) {
        JsonNode internas = detail.path("data").path("midia").path("imagens").path("internas");
        if (!internas.isArray() || internas.isEmpty()) {
            return List.of();
        }

        List<ExtractedImage> images = new ArrayList<>();
        int order = 0;

        for (JsonNode imageNode : internas) {
            JsonNode linkNode = imageNode.path("link");
            if (linkNode.isMissingNode() || linkNode.isNull()) {
                continue;
            }

            String url = linkNode.asText();
            if (url.isBlank()) {
                continue;
            }

            JsonNode thumbnailNode = imageNode.path("linkMiniatura");
            String thumbnailUrl = thumbnailNode.isMissingNode()
                    || thumbnailNode.isNull()
                    || thumbnailNode.asText().isBlank()
                    ? null
                    : thumbnailNode.asText();

            images.add(new ExtractedImage(url, thumbnailUrl, order++));
        }

        return images;
    }

    private List<ExtractedSpecification> extractSpecifications(JsonNode detail) {
        String html = detail.path("data").path("descricaoComplementar").asText("");
        if (html.isBlank()) {
            return List.of();
        }

        Document doc = Jsoup.parse(html);
        Elements allElements = doc.getAllElements();

        Element marker = null;
        for (Element element : allElements) {
            String ownText = element.ownText();
            if (!ownText.isBlank() && ownText.toLowerCase(Locale.ROOT).contains("especifica")) {
                marker = element;
                break;
            }
        }

        if (marker == null) {
            return List.of();
        }

        Element specList = null;
        boolean pastMarker = false;
        for (Element element : allElements) {
            if (element == marker) {
                pastMarker = true;
                continue;
            }
            if (pastMarker && "ul".equalsIgnoreCase(element.tagName())) {
                specList = element;
                break;
            }
        }

        if (specList == null) {
            return List.of();
        }

        List<ExtractedSpecification> specifications = new ArrayList<>();
        int order = 0;

        for (Element item : specList.children()) {
            if (!"li".equalsIgnoreCase(item.tagName())) {
                continue;
            }

            Element strong = item.selectFirst("strong");
            if (strong == null) {
                continue;
            }

            String name = strong.text().replaceAll(":\\s*$", "").trim();
            String itemText = item.text();
            String strongText = strong.text();
            String value = itemText.length() > strongText.length()
                    ? itemText.substring(strongText.length()).trim()
                    : "";

            if (name.isBlank() || value.isBlank()) {
                continue;
            }

            if (name.length() > MAX_SPECIFICATION_NAME_LENGTH || value.length() > MAX_SPECIFICATION_VALUE_LENGTH) {
                log.warn("Especificação ignorada por exceder tamanho máximo (nome=\"{}\")", name);
                continue;
            }

            specifications.add(new ExtractedSpecification(name, value, order++));
        }

        return specifications;
    }

    private record VariationAttributes(String size, String color) {
        static final VariationAttributes EMPTY = new VariationAttributes(null, null);
    }

    private String extractGtin(JsonNode detail) {
        JsonNode node = detail.path("data").path("gtin");
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        String digits = node.asText().replaceAll("\\D", "");
        return isValidGtin(digits) ? digits : null;
    }


    static boolean isValidGtin(String digits) {
        if (digits == null) return false;
        int len = digits.length();
        if (len != 8 && len != 12 && len != 13 && len != 14) return false;
        if (digits.chars().allMatch(c -> c == '0')) return false;

        int sum = 0;
        for (int i = 0; i < len - 1; i++) {
            int d = digits.charAt(len - 2 - i) - '0';
            sum += (i % 2 == 0) ? d * 3 : d;
        }
        int check = (10 - (sum % 10)) % 10;
        return check == digits.charAt(len - 1) - '0';
    }

}