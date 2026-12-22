package com.eduardo.ecomerce.domain.order;

import com.eduardo.ecomerce.domain.category.Category;
import com.eduardo.ecomerce.domain.orderitem.OrderItem;
import com.eduardo.ecomerce.domain.product.Product;
import com.eduardo.ecomerce.domain.productvariant.ProductVariant;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRole;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.encryption-key=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="
})
class OrderRepositoryTest {

    @Autowired private OrderRepository orderRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void findByStatusAndCreatedAtBefore_retornaSomentePendingAnterioresAoCorte() {
        User user = persistUser();
        LocalDateTime cutoff = LocalDateTime.of(2026, 9, 2, 12, 0);
        Order oldPending = persistOrder(user, OrderStatus.PENDING);
        Order oldPaid = persistOrder(user, OrderStatus.PAID);
        Order recentPending = persistOrder(user, OrderStatus.PENDING);
        Order atCutoffPending = persistOrder(user, OrderStatus.PENDING);
        setCreatedAt(oldPending.getId(), cutoff.minusMinutes(1));
        setCreatedAt(oldPaid.getId(), cutoff.minusHours(1));
        setCreatedAt(recentPending.getId(), cutoff.plusMinutes(1));
        setCreatedAt(atCutoffPending.getId(), cutoff);
        entityManager.clear();

        List<Order> result = orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.PENDING, cutoff);

        assertThat(result).extracting(Order::getId).containsExactly(oldPending.getId());
    }

    @Test
    void findByIdForUpdate_pedidoExistente_retornaPedido() {
        Order order = persistOrder(persistUser(), OrderStatus.PENDING);
        entityManager.clear();

        Order result = orderRepository.findByIdForUpdate(order.getId()).orElseThrow();

        assertThat(result.getId()).isEqualTo(order.getId());
    }

    @Test
    void findByIdForUpdate_pedidoInexistente_retornaOptionalVazio() {
        assertThat(orderRepository.findByIdForUpdate(UUID.randomUUID())).isEmpty();
    }

    // ---------- Sync de pedidos site -> Bling ----------

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 19, 15, 0);
    private static final LocalDateTime STALE_BEFORE = NOW.minusMinutes(15);
    private static final LocalDateTime FAILED_BEFORE = NOW.minusMinutes(45);
    private static final int MAX_ATTEMPTS = 5;

    // ----- claimForBlingSync -----

    @Test
    void claimForBlingSync_pending_pegaEMarcaProcessing() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PENDING);

        int claimed = orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS);

        assertThat(claimed).isEqualTo(1);
        Order reloaded = reload(order);
        assertThat(reloaded.getBlingSyncStatus()).isEqualTo(BlingSyncStatus.PROCESSING);
        assertThat(reloaded.getBlingSyncStartedAt()).isEqualTo(NOW);
    }

    @Test
    void claimForBlingSync_failed_pega() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.FAILED);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isEqualTo(1);
    }

    @Test
    void claimForBlingSync_sent_naoPega() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.SENT);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isZero();
        assertThat(reload(order).getBlingSyncStatus()).isEqualTo(BlingSyncStatus.SENT);
    }

    @Test
    void claimForBlingSync_statusNulo_naoPega() {
        Order order = persistBlingOrder(OrderStatus.PAID, null);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isZero();
        assertThat(reload(order).getBlingSyncStatus()).isNull();
    }

    @Test
    void claimForBlingSync_processingRecente_naoPega() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);
        setBlingSyncStartedAt(order.getId(), NOW.minusMinutes(1));

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isZero();
    }

    @Test
    void claimForBlingSync_processingTravado_pegaDeNovo() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);
        setBlingSyncStartedAt(order.getId(), STALE_BEFORE.minusMinutes(1));

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isEqualTo(1);
        assertThat(reload(order).getBlingSyncStartedAt()).isEqualTo(NOW);
    }

    @Test
    void claimForBlingSync_pedidoNaoPaid_naoPega() {
        Order order = persistBlingOrder(OrderStatus.CANCELLED, BlingSyncStatus.PENDING);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isZero();
    }

    @Test
    void claimForBlingSync_segundaChamadaSeguida_naoPega() {
        // simula listener e scheduler disputando o mesmo pedido
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PENDING);

        int first = orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS);
        int second = orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS);

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
    }

    // ----- saveBlingOrderId / markBlingSent / markBlingFailed -----

    @Test
    void saveBlingOrderId_gravaOId() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);

        int updated = orderRepository.saveBlingOrderId(order.getId(), 987654321L);

        assertThat(updated).isEqualTo(1);
        assertThat(reload(order).getBlingOrderId()).isEqualTo(987654321L);
    }

    @Test
    void markBlingSent_marcaSentComDataELimpaErro() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);
        orderRepository.markBlingFailed(order.getId(), "erro anterior");

        orderRepository.markBlingSent(order.getId(), NOW);

        Order reloaded = reload(order);
        assertThat(reloaded.getBlingSyncStatus()).isEqualTo(BlingSyncStatus.SENT);
        assertThat(reloaded.getBlingSyncedAt()).isEqualTo(NOW);
        assertThat(reloaded.getBlingSyncError()).isNull();
    }

    @Test
    void markBlingFailed_marcaFailedGravaErroEIncrementaTentativas() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);

        orderRepository.markBlingFailed(order.getId(), "HTTP 400: produto inválido");

        Order reloaded = reload(order);
        assertThat(reloaded.getBlingSyncStatus()).isEqualTo(BlingSyncStatus.FAILED);
        assertThat(reloaded.getBlingSyncError()).isEqualTo("HTTP 400: produto inválido");
        assertThat(reloaded.getBlingSyncAttempts()).isEqualTo(1);

        orderRepository.markBlingFailed(order.getId(), "HTTP 500");

        assertThat(reload(order).getBlingSyncAttempts()).isEqualTo(2);
        assertThat(reload(order).getBlingSyncError()).isEqualTo("HTTP 500");
    }

    // ----- findIdsForBlingRetry -----

    @Test
    void findIdsForBlingRetry_trazSomenteParadosOrdenadosPorPaidAt() {
        Order pending = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PENDING);
        Order failed = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.FAILED);
        Order stuck = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);
        Order recentPending = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PENDING);
        Order recentFailed = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.FAILED);
        Order recentProcessing = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);
        Order exhausted = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.FAILED);
        Order sent = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.SENT);
        Order legacy = persistBlingOrder(OrderStatus.PAID, null);
        Order cancelled = persistBlingOrder(OrderStatus.CANCELLED, BlingSyncStatus.PENDING);

        setPaidAt(pending.getId(), NOW.minusMinutes(16));
        setPaidAt(failed.getId(), NOW.minusMinutes(50));
        setBlingSyncStartedAt(failed.getId(), FAILED_BEFORE.minusMinutes(1));
        setPaidAt(stuck.getId(), NOW.minusMinutes(20));
        setBlingSyncStartedAt(stuck.getId(), STALE_BEFORE.minusMinutes(1));
        setPaidAt(recentPending.getId(), NOW.minusMinutes(5));
        setPaidAt(recentFailed.getId(), NOW.minusMinutes(50));
        setBlingSyncStartedAt(recentFailed.getId(), NOW.minusMinutes(20));
        setBlingSyncStartedAt(recentProcessing.getId(), NOW.minusMinutes(1));
        setPaidAt(exhausted.getId(), NOW.minusMinutes(60));
        setBlingSyncAttempts(exhausted.getId(), MAX_ATTEMPTS);
        setPaidAt(cancelled.getId(), NOW.minusMinutes(40));
        entityManager.clear();

        List<UUID> result = orderRepository.findIdsForBlingRetry(MAX_ATTEMPTS, STALE_BEFORE, FAILED_BEFORE);

        assertThat(result).containsExactly(failed.getId(), stuck.getId(), pending.getId());
        assertThat(result).doesNotContain(recentPending.getId(), recentFailed.getId(), recentProcessing.getId(),
                exhausted.getId(), sent.getId(), legacy.getId(), cancelled.getId());
    }

    // ----- resetBlingSyncForResend -----

    @Test
    void resetBlingSyncForResend_failed_voltaParaPendingZerandoTentativasEErro() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.FAILED);
        setBlingSyncAttempts(order.getId(), MAX_ATTEMPTS);
        orderRepository.markBlingFailed(order.getId(), "HTTP 400");

        int updated = orderRepository.resetBlingSyncForResend(order.getId());

        assertThat(updated).isEqualTo(1);
        Order reloaded = reload(order);
        assertThat(reloaded.getBlingSyncStatus()).isEqualTo(BlingSyncStatus.PENDING);
        assertThat(reloaded.getBlingSyncAttempts()).isZero();
        assertThat(reloaded.getBlingSyncError()).isNull();
    }

    @Test
    void resetBlingSyncForResend_pedidoAntigoComStatusNulo_entraNaFila() {
        Order order = persistBlingOrder(OrderStatus.PAID, null);

        assertThat(orderRepository.resetBlingSyncForResend(order.getId())).isEqualTo(1);
        assertThat(reload(order).getBlingSyncStatus()).isEqualTo(BlingSyncStatus.PENDING);
    }

    @Test
    void resetBlingSyncForResend_pending_permite() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PENDING);

        assertThat(orderRepository.resetBlingSyncForResend(order.getId())).isEqualTo(1);
    }

    @Test
    void resetBlingSyncForResend_sentOuProcessing_naoPermite() {
        Order sent = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.SENT);
        Order processing = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);

        assertThat(orderRepository.resetBlingSyncForResend(sent.getId())).isZero();
        assertThat(orderRepository.resetBlingSyncForResend(processing.getId())).isZero();
        assertThat(reload(sent).getBlingSyncStatus()).isEqualTo(BlingSyncStatus.SENT);
        assertThat(reload(processing).getBlingSyncStatus()).isEqualTo(BlingSyncStatus.PROCESSING);
    }

    @Test
    void resetBlingSyncForResend_pedidoNaoPago_naoPermite() {
        Order order = persistBlingOrder(OrderStatus.PENDING, null);

        assertThat(orderRepository.resetBlingSyncForResend(order.getId())).isZero();
    }

    // ----- venda local (DELIVERED + LOCAL) -----

    @Test
    void claimForBlingSync_vendaLocalEntregue_pega() {
        Order order = persistBlingOrder(OrderStatus.DELIVERED, BlingSyncStatus.PENDING, OrderChannel.LOCAL);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isEqualTo(1);
    }

    @Test
    void claimForBlingSync_pedidoDoSiteEntregue_naoPega() {
        Order order = persistBlingOrder(OrderStatus.DELIVERED, BlingSyncStatus.PENDING, OrderChannel.SITE);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isZero();
    }

    @Test
    void claimForBlingSync_failedNoLimiteDeTentativas_naoPega() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.FAILED);
        setBlingSyncAttempts(order.getId(), MAX_ATTEMPTS);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isZero();
        assertThat(reload(order).getBlingSyncStatus()).isEqualTo(BlingSyncStatus.FAILED);
    }

    @Test
    void claimForBlingSync_failedAbaixoDoLimite_pega() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.FAILED);
        setBlingSyncAttempts(order.getId(), MAX_ATTEMPTS - 1);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isEqualTo(1);
    }

    @Test
    void claimForBlingSync_processingTravadoNoLimite_pegaDeNovo() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PROCESSING);
        setBlingSyncStartedAt(order.getId(), STALE_BEFORE.minusMinutes(1));
        setBlingSyncAttempts(order.getId(), MAX_ATTEMPTS);

        assertThat(orderRepository.claimForBlingSync(order.getId(), NOW, STALE_BEFORE, MAX_ATTEMPTS)).isEqualTo(1);
    }

    @Test
    void findIdsForBlingRetry_incluiVendaLocalEntregueEIgnoraSiteEntregue() {
        Order local = persistBlingOrder(OrderStatus.DELIVERED, BlingSyncStatus.FAILED, OrderChannel.LOCAL);
        Order siteDelivered = persistBlingOrder(OrderStatus.DELIVERED, BlingSyncStatus.FAILED, OrderChannel.SITE);
        setPaidAt(local.getId(), FAILED_BEFORE.minusMinutes(1));
        setPaidAt(siteDelivered.getId(), FAILED_BEFORE.minusMinutes(1));
        entityManager.clear();

        List<UUID> result = orderRepository.findIdsForBlingRetry(MAX_ATTEMPTS, STALE_BEFORE, FAILED_BEFORE);

        assertThat(result).contains(local.getId()).doesNotContain(siteDelivered.getId());
    }

    @Test
    void resetBlingSyncForResend_vendaLocalFalhou_permite() {
        Order order = persistBlingOrder(OrderStatus.DELIVERED, BlingSyncStatus.FAILED, OrderChannel.LOCAL);

        assertThat(orderRepository.resetBlingSyncForResend(order.getId())).isEqualTo(1);
    }

    @Test
    void channelECustomerName_persistidos() {
        Order order = persistBlingOrder(OrderStatus.DELIVERED, BlingSyncStatus.PENDING, OrderChannel.LOCAL);
        jdbcTemplate.update("UPDATE orders SET customer_name = ? WHERE id = ?", "Cris vizinha", order.getId());

        Order reloaded = reload(order);
        assertThat(reloaded.getChannel()).isEqualTo(OrderChannel.LOCAL);
        assertThat(reloaded.getCustomerName()).isEqualTo("Cris vizinha");
    }

    // ----- findWithItemsById -----

    @Test
    void findWithItemsById_carregaItensVarianteProdutoEUsuarioParaUsoForaDaSessao() {
        Order order = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.PENDING);
        persistItem(order, "Short Moletinho", 16702195792L);
        entityManager.flush();
        entityManager.clear();

        Order loaded = orderRepository.findWithItemsById(order.getId()).orElseThrow();
        entityManager.clear(); // simula uso fora da transação/sessão (o sync roda sem tx aberta)

        assertThat(loaded.getItems()).hasSize(1);
        OrderItem item = loaded.getItems().get(0);
        assertThat(item.getVariant().getBlingVariationId()).isEqualTo(16702195792L);
        assertThat(item.getVariant().getProduct().getName()).isEqualTo("Short Moletinho");
        assertThat(loaded.getUser().getEmail()).endsWith("@teste.com");
    }

    @Test
    void findWithItemsById_idInexistente_vazio() {
        assertThat(orderRepository.findWithItemsById(UUID.randomUUID())).isEmpty();
    }

    private void persistItem(Order order, String productName, Long blingVariationId) {
        Category category = new Category();
        category.setName("Categoria " + UUID.randomUUID());
        entityManager.persist(category);

        Product product = new Product();
        product.setName(productName);
        product.setCategory(category);
        entityManager.persist(product);

        ProductVariant variant = new ProductVariant();
        variant.setProduct(product);
        variant.setPrice(new BigDecimal("49.90"));
        variant.setStock(10);
        variant.setBlingVariationId(blingVariationId);
        entityManager.persist(variant);

        OrderItem item = new OrderItem();
        item.setOrder(order);
        item.setVariant(variant);
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("49.90"));
        entityManager.persist(item);
    }

    // ----- constraint -----

    @Test
    void blingOrderIdDuplicado_violaConstraintUnique() {
        Order first = persistBlingOrder(OrderStatus.PAID, BlingSyncStatus.SENT);
        orderRepository.saveBlingOrderId(first.getId(), 111L);

        Order second = new Order();
        second.setUser(persistUser());
        second.setTotal(new BigDecimal("50.00"));
        second.setStatus(OrderStatus.PAID);
        second.setBlingOrderId(111L);

        assertThatThrownBy(() -> orderRepository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class);
    }


    private Order persistBlingOrder(OrderStatus status, BlingSyncStatus blingStatus) {
        return persistBlingOrder(status, blingStatus, OrderChannel.SITE);
    }

    private Order persistBlingOrder(OrderStatus status, BlingSyncStatus blingStatus, OrderChannel channel) {
        Order order = new Order();
        order.setChannel(channel);
        order.setUser(persistUser());
        order.setTotal(new BigDecimal("100.00"));
        order.setStatus(status);
        order.setBlingSyncStatus(blingStatus);
        orderRepository.saveAndFlush(order);
        return order;
    }

    private Order reload(Order order) {
        entityManager.clear();
        return orderRepository.findById(order.getId()).orElseThrow();
    }

    private void setPaidAt(UUID orderId, LocalDateTime paidAt) {
        jdbcTemplate.update("UPDATE orders SET paid_at = ? WHERE id = ?", paidAt, orderId);
    }

    private void setBlingSyncStartedAt(UUID orderId, LocalDateTime startedAt) {
        jdbcTemplate.update("UPDATE orders SET bling_sync_started_at = ? WHERE id = ?", startedAt, orderId);
    }

    private void setBlingSyncAttempts(UUID orderId, int attempts) {
        jdbcTemplate.update("UPDATE orders SET bling_sync_attempts = ? WHERE id = ?", attempts, orderId);
    }

    private User persistUser() {
        User user = new User();
        user.setName("Cliente Teste");
        user.setEmail(UUID.randomUUID() + "@teste.com");
        user.setPassword("password");
        user.setRole(UserRole.CLIENT);
        entityManager.persist(user);
        return user;
    }

    private Order persistOrder(User user, OrderStatus status) {
        Order order = new Order();
        order.setUser(user);
        order.setTotal(new BigDecimal("100.00"));
        order.setStatus(status);
        orderRepository.saveAndFlush(order);
        return order;
    }

    private void setCreatedAt(UUID orderId, LocalDateTime createdAt) {
        jdbcTemplate.update("UPDATE orders SET created_at = ? WHERE id = ?", createdAt, orderId);
    }
}
