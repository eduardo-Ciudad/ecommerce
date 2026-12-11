package com.eduardo.ecomerce.domain.productvariant;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SizeSorterTest {

    @Test
    void ordenaBebeNumerosLetrasEDesconhecidosNoFim() {
        List<String> sorted = SizeSorter.sort(List.of("GG", "10", "Único", "M bebê", "2", "P", "RN", "G bebê", "P bebê", "18", "M"));

        assertThat(sorted).containsExactly("RN", "P bebê", "M bebê", "G bebê", "2", "10", "18", "P", "M", "GG", "Único");
    }

    @Test
    void numerosEmOrdemNumericaENaoAlfabetica() {
        assertThat(SizeSorter.sort(List.of("10", "2", "1", "12", "4"))).containsExactly("1", "2", "4", "10", "12");
    }

    @Test
    void removeDuplicadosVaziosENulos() {
        assertThat(SizeSorter.sort(Arrays.asList("4", " 4 ", "", null, "   ", "6"))).containsExactly("4", "6");
    }

    @Test
    void ignoraMaiusculaNaComparacaoDosConhecidos() {
        assertThat(SizeSorter.sort(List.of("g", "p bebê", "4"))).containsExactly("p bebê", "4", "g");
    }

    @Test
    void listaVaziaOuNula_retornaVazia() {
        assertThat(SizeSorter.sort(List.of())).isEmpty();
        assertThat(SizeSorter.sort(null)).isEmpty();
    }
}
