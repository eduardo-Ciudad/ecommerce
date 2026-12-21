package com.eduardo.ecomerce.infra.security;

import com.eduardo.ecomerce.controller.AuthController;
import com.eduardo.ecomerce.controller.InfinitePayController;
import com.eduardo.ecomerce.controller.PaymentController;
import com.eduardo.ecomerce.controller.ProductController;
import com.eduardo.ecomerce.controller.OrderController;
import com.eduardo.ecomerce.dto.output.common.PageResponse;
import com.eduardo.ecomerce.dto.output.order.OrderOutput;
import com.eduardo.ecomerce.infra.payment.WebhookSignatureValidator;
import com.eduardo.ecomerce.dto.output.auth.AuthOutput;
import com.eduardo.ecomerce.service.AuthService;
import com.eduardo.ecomerce.service.GoogleAuthService;
import com.eduardo.ecomerce.service.OrderService;
import com.eduardo.ecomerce.service.PaymentService;
import com.eduardo.ecomerce.service.ProductService;
import com.eduardo.ecomerce.service.bling.BlingContactSearchService;
import com.eduardo.ecomerce.service.bling.BlingOrderSyncService;
import com.eduardo.ecomerce.service.payment.InfinitePayCheckoutService;
import com.eduardo.ecomerce.service.payment.InfinitePayConfirmation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.stream.Stream;
import java.util.List;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.mockito.Mockito.when;

@WebMvcTest(
        controllers = {ProductController.class, AuthController.class, PaymentController.class, OrderController.class,
                InfinitePayController.class},
        properties = "app.cors.allowed-origins=http://localhost"
)
@Import({SecurityConfig.class, RateLimitFilter.class, JwtFilter.class})
class SecurityConfigAuthorizationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    @MockitoBean
    private ProductService productService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private GoogleAuthService googleAuthService;

    @MockitoBean
    private PaymentService paymentService;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private WebhookSignatureValidator webhookSignatureValidator;

    @MockitoBean
    private BlingOrderSyncService blingOrderSyncService;

    @MockitoBean
    private BlingContactSearchService blingContactSearchService;

    @MockitoBean
    private InfinitePayCheckoutService infinitePayCheckoutService;

    @MockitoBean
    private com.eduardo.ecomerce.service.ProductComplementService productComplementService;

    @Test
    @DisplayName("Webhook da InfinitePay é público (sem autenticação)")
    void infinitePayWebhookIsPublic() throws Exception {
        when(infinitePayCheckoutService.confirm("pedido", "trx", "abc")).thenReturn(InfinitePayConfirmation.NOT_PAID);

        mockMvc.perform(post("/payments/infinitepay/webhook")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"order_nsu\":\"pedido\",\"transaction_nsu\":\"trx\",\"invoice_slug\":\"abc\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("POST /auth/google é público e devolve o par de tokens")
    void googleLoginIsPublic() throws Exception {
        when(googleAuthService.authenticate("id-token")).thenReturn(new AuthOutput("access", "refresh"));

        mockMvc.perform(post("/auth/google")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"credential\":\"id-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("authorizationMatrix")
    @DisplayName("Deve preservar a matriz de autorização dos principais endpoints")
    void preservesAuthorizationMatrix(
            String scenario,
            MockHttpServletRequestBuilder request,
            int expectedStatus
    ) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().is(expectedStatus));
    }

    @Test
    @DisplayName("GET /orders/admin deve bloquear cliente sem papel ADMIN")
    void adminOrdersRejectsNonAdminUser() throws Exception {
        mockMvc.perform(get("/orders/admin").with(user("cliente").roles("CLIENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /orders/admin deve retornar pedidos de usuários distintos ao ADMIN")
    void adminOrdersReturnsOrdersFromDifferentUsers() throws Exception {
        UUID firstUser = UUID.randomUUID();
        UUID secondUser = UUID.randomUUID();
        OrderOutput firstOrder = orderOutput(UUID.randomUUID(), firstUser);
        OrderOutput secondOrder = orderOutput(UUID.randomUUID(), secondUser);
        when(orderService.findAll(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new PageResponse<>(List.of(firstOrder, secondOrder), 0, 20, 2, 1));

        mockMvc.perform(get("/orders/admin").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].userId").value(firstUser.toString()))
                .andExpect(jsonPath("$.content[1].userId").value(secondUser.toString()));
    }

    @Test
    @DisplayName("POST /orders/admin/{id}/bling/resend sem autenticação retorna 401")
    void blingResendRejectsAnonymous() throws Exception {
        mockMvc.perform(post("/orders/admin/" + UUID.randomUUID() + "/bling/resend"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /orders/admin/{id}/bling/resend bloqueia cliente sem papel ADMIN")
    void blingResendRejectsNonAdminUser() throws Exception {
        mockMvc.perform(post("/orders/admin/" + UUID.randomUUID() + "/bling/resend")
                        .with(user("cliente").roles("CLIENT")))
                .andExpect(status().isForbidden());
        org.mockito.Mockito.verifyNoInteractions(blingOrderSyncService);
    }

    @Test
    @DisplayName("POST /orders/admin/{id}/bling/resend permite ADMIN e devolve o pedido atualizado")
    void blingResendAllowsAdmin() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderService.findByIdForAdmin(orderId)).thenReturn(orderOutput(orderId, UUID.randomUUID()));

        mockMvc.perform(post("/orders/admin/" + orderId + "/bling/resend").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId.toString()));
        org.mockito.Mockito.verify(blingOrderSyncService).resend(orderId);
    }

    @Test
    @DisplayName("POST /orders/admin/local-sales sem autenticação retorna 401")
    void localSaleRejectsAnonymous() throws Exception {
        mockMvc.perform(post("/orders/admin/local-sales")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /orders/admin/local-sales bloqueia cliente sem papel ADMIN")
    void localSaleRejectsNonAdminUser() throws Exception {
        mockMvc.perform(post("/orders/admin/local-sales")
                        .with(user("cliente").roles("CLIENT"))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        org.mockito.Mockito.verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("GET /orders/admin/local-sales/customers sem autenticação retorna 401")
    void localSaleCustomerSearchRejectsAnonymous() throws Exception {
        mockMvc.perform(get("/orders/admin/local-sales/customers").param("q", "Cris"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /orders/admin/local-sales/customers bloqueia cliente sem papel ADMIN")
    void localSaleCustomerSearchRejectsNonAdminUser() throws Exception {
        mockMvc.perform(get("/orders/admin/local-sales/customers").param("q", "Cris")
                        .with(user("cliente").roles("CLIENT")))
                .andExpect(status().isForbidden());
        org.mockito.Mockito.verifyNoInteractions(blingContactSearchService);
    }

    @Test
    @DisplayName("GET /orders/admin/local-sales/customers devolve contatos para ADMIN")
    void localSaleCustomerSearchAllowsAdmin() throws Exception {
        when(blingContactSearchService.search("Cris")).thenReturn(List.of(
                new com.eduardo.ecomerce.dto.output.order.BlingContactOutput(123L, "Cris Vizinha", null, "17996247172")));

        mockMvc.perform(get("/orders/admin/local-sales/customers").param("q", "Cris")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(123))
                .andExpect(jsonPath("$[0].name").value("Cris Vizinha"));
    }

    private static OrderOutput orderOutput(UUID orderId, UUID userId) {
        return new OrderOutput(
                orderId, userId, java.math.BigDecimal.TEN,
                com.eduardo.ecomerce.domain.order.OrderStatus.PENDING,
                null, null, null, null, null,
                null, null, null, null, null, null, null, null,
                List.of(), java.time.LocalDateTime.now(),
                null, java.math.BigDecimal.ZERO,
                false, null, null,
                com.eduardo.ecomerce.domain.order.OrderChannel.SITE, null, null,
                null, null, null
        );
    }

    private static Stream<Arguments> authorizationMatrix() {
        return Stream.of(
                Arguments.of(
                        "produto público sem autenticação",
                        get("/products"),
                        HttpStatus.OK.value()
                ),
                Arguments.of(
                        "peça do comprar junto pública sem autenticação",
                        get("/products/" + java.util.UUID.randomUUID() + "/complement"),
                        HttpStatus.NO_CONTENT.value()
                ),
                Arguments.of(
                        "alteração de senha sem autenticação",
                        post("/auth/change-password"),
                        // Sem autenticação → 401 (HttpStatusEntryPoint no SecurityConfig).
                        // Usuário autenticado sem permissão continua recebendo 403.
                        HttpStatus.UNAUTHORIZED.value()
                ),
                Arguments.of(
                        "criação de produto por usuário sem papel ADMIN",
                        post("/products").with(user("cliente").roles("USER")),
                        HttpStatus.FORBIDDEN.value()
                ),
                Arguments.of(
                        "checkout InfinitePay sem autenticação",
                        post("/payments/infinitepay/checkout"),
                        HttpStatus.UNAUTHORIZED.value()
                ),
                Arguments.of(
                        "confirmação InfinitePay sem autenticação",
                        post("/payments/infinitepay/confirm"),
                        HttpStatus.UNAUTHORIZED.value()
                ),
                Arguments.of(
                        "webhook de pagamento sem autenticação",
                        post("/payments/webhook"),
                        HttpStatus.BAD_REQUEST.value()
                )
        );
    }
}
