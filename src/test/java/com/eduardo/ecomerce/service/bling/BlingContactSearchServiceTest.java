package com.eduardo.ecomerce.service.bling;

import com.eduardo.ecomerce.dto.output.order.BlingContactOutput;
import com.eduardo.ecomerce.infra.bling.BlingClient;
import com.eduardo.ecomerce.infra.bling.BlingIntegrationException;
import com.eduardo.ecomerce.infra.exception.ExternalServiceException;
import com.eduardo.ecomerce.service.BlingService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BlingContactSearchServiceTest {

    private static final String TOKEN = "token";

    @Mock private BlingClient blingClient;
    @Mock private BlingService blingService;

    private final ObjectMapper json = new ObjectMapper();
    private BlingContactSearchService service;

    @BeforeEach
    void setUp() {
        service = new BlingContactSearchService(blingClient, blingService);
        lenient().when(blingService.callBling(any())).thenAnswer(invocation -> {
            Function<String, JsonNode> call = invocation.getArgument(0);
            return call.apply(TOKEN);
        });
    }

    private JsonNode node(String value) {
        try {
            return json.readTree(value);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    @Test
    void termoNuloOuCurto_naoChamaOBling() {
        assertThat(service.search(null)).isEmpty();
        assertThat(service.search("  ")).isEmpty();
        assertThat(service.search(" Cr ")).isEmpty();
        assertThat(service.search("(1")).isEmpty();

        verifyNoInteractions(blingClient, blingService);
    }

    @Test
    void termoComTexto_mandaOTermoAparadoComLimite() {
        when(blingClient.searchContacts(TOKEN, "Cris vizinha", BlingContactSearchService.LIMIT))
                .thenReturn(node("{\"data\":[]}"));

        assertThat(service.search("  Cris vizinha ")).isEmpty();

        verify(blingClient).searchContacts(TOKEN, "Cris vizinha", BlingContactSearchService.LIMIT);
    }

    @Test
    void termoSoComDigitosEMascara_mandaSoOsDigitos() {
        when(blingClient.searchContacts(TOKEN, "17996247172", BlingContactSearchService.LIMIT))
                .thenReturn(node("{\"data\":[]}"));

        service.search("(17) 99624-7172");

        verify(blingClient).searchContacts(TOKEN, "17996247172", BlingContactSearchService.LIMIT);
    }

    @Test
    void mapeiaIdNomeDocumentoECelular() {
        when(blingClient.searchContacts(anyString(), anyString(), anyInt())).thenReturn(node("""
                {"data":[{"id":123,"nome":"Cris Vizinha","situacao":"A","numeroDocumento":"52998224725",
                          "telefone":"1733334444","celular":"17996247172"}]}
                """));

        List<BlingContactOutput> result = service.search("Cris");

        assertThat(result).containsExactly(
                new BlingContactOutput(123L, "Cris Vizinha", "52998224725", "17996247172"));
    }

    @Test
    void semCelular_usaTelefoneFixo_eCamposVaziosViramNull() {
        when(blingClient.searchContacts(anyString(), anyString(), anyInt())).thenReturn(node("""
                {"data":[{"id":124,"nome":"Ana","situacao":"A","numeroDocumento":"","telefone":"1733334444","celular":" "}]}
                """));

        assertThat(service.search("Ana Paula")).containsExactly(
                new BlingContactOutput(124L, "Ana", null, "1733334444"));
    }

    @Test
    void ignoraInativosESemId() {
        when(blingClient.searchContacts(anyString(), anyString(), anyInt())).thenReturn(node("""
                {"data":[
                  {"id":1,"nome":"Ativa","situacao":"A"},
                  {"id":2,"nome":"Inativa","situacao":"I"},
                  {"id":3,"nome":"Excluida","situacao":"E"},
                  {"nome":"Sem id","situacao":"A"},
                  {"id":4,"nome":"Sem situacao"}
                ]}
                """));

        assertThat(service.search("teste")).extracting(BlingContactOutput::id).containsExactly(1L, 4L);
    }

    @Test
    void respostaSemData_devolveListaVazia() {
        when(blingClient.searchContacts(anyString(), anyString(), anyInt())).thenReturn(node("{}"));

        assertThat(service.search("Cris")).isEmpty();
    }

    @Test
    void falhaNoBling_viraExternalServiceException() {
        doThrow(new BlingIntegrationException("timeout", null)).when(blingService).callBling(any());

        assertThatThrownBy(() -> service.search("Cris"))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("Bling");
    }
}
