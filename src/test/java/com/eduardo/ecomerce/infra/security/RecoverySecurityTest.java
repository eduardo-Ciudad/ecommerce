package com.eduardo.ecomerce.infra.security;

import com.eduardo.ecomerce.controller.AdminRecoveryController;
import com.eduardo.ecomerce.controller.CartController;
import com.eduardo.ecomerce.domain.recovery.RecoveryChannel;
import com.eduardo.ecomerce.domain.user.User;
import com.eduardo.ecomerce.domain.user.UserRole;
import com.eduardo.ecomerce.dto.output.cart.CartOutput;
import com.eduardo.ecomerce.dto.output.cart.ReorderOutput;
import com.eduardo.ecomerce.dto.output.recovery.RecoveryContactOutput;
import com.eduardo.ecomerce.service.CartService;
import com.eduardo.ecomerce.service.recovery.OrderRecoveryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {AdminRecoveryController.class, CartController.class},
        properties = "app.cors.allowed-origins=http://localhost"
)
@Import({SecurityConfig.class, RateLimitFilter.class, JwtFilter.class})
class RecoverySecurityTest {

    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final UUID CLIENT_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    @MockitoBean
    private OrderRecoveryService recoveryService;

    @MockitoBean
    private CartService cartService;

    private static User principal(UUID id, UserRole role) {
        User user = new User();
        user.setId(id);
        user.setEmail(role.name().toLowerCase() + "@example.com");
        user.setRole(role);
        return user;
    }

    @Test
    @DisplayName("Cliente não acessa a lista de pedidos não pagos")
    void clientCannotListUnpaidOrders() throws Exception {
        mockMvc.perform(get("/admin/recovery/orders").with(user(principal(CLIENT_ID, UserRole.CLIENT))))
                .andExpect(status().isForbidden());

        verify(recoveryService, never()).listUnpaid(anyInt(), any());
    }

    @Test
    @DisplayName("Admin lista pedidos não pagos")
    void adminCanListUnpaidOrders() throws Exception {
        when(recoveryService.listUnpaid(30, null)).thenReturn(List.of());

        mockMvc.perform(get("/admin/recovery/orders").with(user(principal(ADMIN_ID, UserRole.ADMIN))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Registro de contato guarda o admin logado")
    void adminRegistersContactAsHimself() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(recoveryService.registerContact(eq(orderId), eq(RecoveryChannel.WHATSAPP), any(), eq(ADMIN_ID)))
                .thenReturn(new RecoveryContactOutput(UUID.randomUUID(), RecoveryChannel.WHATSAPP, null, OffsetDateTime.now()));

        mockMvc.perform(post("/admin/recovery/orders/" + orderId + "/contacts")
                        .with(user(principal(ADMIN_ID, UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"WHATSAPP\"}"))
                .andExpect(status().isCreated());

        verify(recoveryService).registerContact(eq(orderId), eq(RecoveryChannel.WHATSAPP), any(), eq(ADMIN_ID));
    }

    @Test
    @DisplayName("E-mail de recuperação sem assunto é rejeitado")
    void emailWithoutSubjectIsBadRequest() throws Exception {
        mockMvc.perform(post("/admin/recovery/orders/" + UUID.randomUUID() + "/email")
                        .with(user(principal(ADMIN_ID, UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"\",\"body\":\"Oi\"}"))
                .andExpect(status().isBadRequest());

        verify(recoveryService, never()).sendEmail(any(), any(), any(), any());
    }

    @Test
    @DisplayName("Refazer pedido exige login")
    void reorderRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/cart/reorder/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Cliente refaz o próprio pedido")
    void clientCanReorder() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(cartService.addItemsFromOrder(CLIENT_ID, orderId)).thenReturn(new ReorderOutput(
                new CartOutput(UUID.randomUUID(), CLIENT_ID, List.of(), LocalDateTime.now()), List.of()));

        mockMvc.perform(post("/cart/reorder/" + orderId).with(user(principal(CLIENT_ID, UserRole.CLIENT))))
                .andExpect(status().isOk());

        verify(cartService).addItemsFromOrder(CLIENT_ID, orderId);
    }
}
