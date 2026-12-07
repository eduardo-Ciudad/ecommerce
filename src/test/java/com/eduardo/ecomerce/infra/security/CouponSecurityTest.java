package com.eduardo.ecomerce.infra.security;

import com.eduardo.ecomerce.controller.CouponController;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRole;
import com.eduardo.ecomerce.dto.output.coupon.AvailableCouponOutput;
import com.eduardo.ecomerce.dto.output.coupon.CouponHighlightOutput;
import com.eduardo.ecomerce.dto.output.coupon.CouponOutput;
import com.eduardo.ecomerce.dto.output.coupon.CouponValidationOutput;
import com.eduardo.ecomerce.infra.exception.BusinessException;
import com.eduardo.ecomerce.service.CouponService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 * Atenção: o RateLimitFilter limita /coupons a 10 requisições/min por IP.
 * Todos os testes desta classe compartilham o mesmo contexto (e o mesmo IP do MockMvc),
 * então mantenha o total de requisições abaixo de 10 ou separe em outra classe.
 */
@WebMvcTest(
        controllers = CouponController.class,
        properties = "app.cors.allowed-origins=http://localhost"
)
@Import({SecurityConfig.class, RateLimitFilter.class, JwtFilter.class})
class CouponSecurityTest {

    private static final String VALID_BODY = """
            {"code": "teste10", "discountPercent": 10}
            """;

    private static final UUID CLIENT_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    /** O /validate lê o id do usuário logado via SecurityUtils, então o principal precisa ser o User do domínio. */
    private static User client() {
        User user = new User();
        user.setId(CLIENT_ID);
        user.setEmail("cliente@example.com");
        user.setRole(UserRole.CLIENT);
        return user;
    }

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    @MockitoBean
    private CouponService couponService;

    @Test
    @DisplayName("Cliente autenticado consegue validar cupom no checkout")
    void clientCanValidateCoupon() throws Exception {
        when(couponService.validateForCheckout("teste10", CLIENT_ID))
                .thenReturn(new CouponValidationOutput("TESTE10", new BigDecimal("10.00"), false, null));

        mockMvc.perform(get("/coupons/validate").param("code", "teste10")
                        .with(user(client())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("TESTE10"))
                .andExpect(jsonPath("$.discountPercent").value(10.00));
    }

    @Test
    @DisplayName("Cupom inválido no checkout retorna 422")
    void invalidCouponReturnsUnprocessable() throws Exception {
        when(couponService.validateForCheckout("errado", CLIENT_ID))
                .thenThrow(new BusinessException("Cupom inválido"));

        mockMvc.perform(get("/coupons/validate").param("code", "errado")
                        .with(user(client())))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("Validar cupom sem login é bloqueado")
    void validateRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/coupons/validate").param("code", "teste10"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Cliente autenticado vê os cupons disponíveis para ele")
    void clientCanListAvailableCoupons() throws Exception {
        when(couponService.findAvailableFor(CLIENT_ID)).thenReturn(List.of(
                new AvailableCouponOutput("BEMVINDO10", new BigDecimal("10.00"), true, false, null)));

        mockMvc.perform(get("/coupons/available").with(user(client())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("BEMVINDO10"))
                .andExpect(jsonPath("$[0].firstPurchaseOnly").value(true));
    }

    @Test
    @DisplayName("Cupons disponíveis sem login é bloqueado")
    void availableRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/coupons/available"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Cupom em destaque é público")
    void highlightIsPublic() throws Exception {
        when(couponService.findHighlight()).thenReturn(Optional.of(
                new CouponHighlightOutput("BEMVINDO10", new BigDecimal("10.00"), null)));

        mockMvc.perform(get("/coupons/highlight"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("BEMVINDO10"));
    }

    @Test
    @DisplayName("Sem cupom em destaque responde 204")
    void highlightWithoutCouponReturnsNoContent() throws Exception {
        when(couponService.findHighlight()).thenReturn(Optional.empty());

        mockMvc.perform(get("/coupons/highlight"))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Cliente não consegue criar cupom")
    void clientCannotCreateCoupon() throws Exception {
        mockMvc.perform(post("/coupons").with(user("cliente").roles("CLIENT"))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());

        verify(couponService, never()).create(any());
    }

    @Test
    @DisplayName("Cliente não consegue listar cupons")
    void clientCannotListCoupons() throws Exception {
        mockMvc.perform(get("/coupons").with(user("cliente").roles("CLIENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin cria cupom com sucesso")
    void adminCanCreateCoupon() throws Exception {
        when(couponService.create(any())).thenReturn(
                new CouponOutput(UUID.randomUUID(), "TESTE10", new BigDecimal("10.00"), true,
                        false, null, null, null, null, false, 0, LocalDateTime.now()));

        mockMvc.perform(post("/coupons").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("TESTE10"));
    }

    @Test
    @DisplayName("Desconto acima de 90% é rejeitado na validação do DTO")
    void rejectsDiscountAboveLimit() throws Exception {
        mockMvc.perform(post("/coupons").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code": "TUDO", "discountPercent": 95}
                                """))
                .andExpect(status().isBadRequest());

        verify(couponService, never()).create(any());
    }
}