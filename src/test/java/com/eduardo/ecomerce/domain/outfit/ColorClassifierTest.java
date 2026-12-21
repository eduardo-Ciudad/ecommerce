package com.eduardo.ecomerce.domain.outfit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.eduardo.ecomerce.domain.outfit.ColorFamily.AMARELO;
import static com.eduardo.ecomerce.domain.outfit.ColorFamily.AZUL;
import static com.eduardo.ecomerce.domain.outfit.ColorFamily.LARANJA;
import static com.eduardo.ecomerce.domain.outfit.ColorFamily.ROSA;
import static com.eduardo.ecomerce.domain.outfit.ColorFamily.ROXO;
import static com.eduardo.ecomerce.domain.outfit.ColorFamily.VERDE;
import static com.eduardo.ecomerce.domain.outfit.ColorFamily.VERMELHO;
import static org.assertj.core.api.Assertions.assertThat;

class ColorClassifierTest {

    @ParameterizedTest
    @ValueSource(strings = {"preta", "Preto", "branca", "Off-White", "off white", "Off White", "creme", "bege natural",
            "natural com dourado", "off white e azul marinho", "Azul Marinho", "jeans claro", "cinza mescla",
            "cinza chumbo", "caramelo", "grafite", "prata", "Off-White e Caramelo", "preto e bege"})
    void coresNeutras_viramPecaTodaNeutra(String color) {
        ColorProfile profile = ColorClassifier.classify(color);

        assertThat(profile.known()).isTrue();
        assertThat(profile.isNeutralOnly()).as(color).isTrue();
        assertThat(profile.patterned()).as(color).isFalse();
    }

    @Test
    void neutroComCor_ficaSoComAFamiliaColorida() {
        assertThat(ColorClassifier.classify("chumbo e laranja").colorful()).containsExactly(LARANJA);
        assertThat(ColorClassifier.classify("Off-White e Verde").colorful()).containsExactly(VERDE);
        assertThat(ColorClassifier.classify("branco e lilás").colorful()).containsExactly(ROXO);
    }

    @Test
    void duasCores_guardaAsDuasFamilias() {
        assertThat(ColorClassifier.classify("rosa e azul").colorful()).containsExactlyInAnyOrder(ROSA, AZUL);
        assertThat(ColorClassifier.classify("branca-azul-preta").colorful()).containsExactly(AZUL);
    }

    @Test
    void azulMarinho_ehNeutroMasAzulClaroEhAzul() {
        assertThat(ColorClassifier.classify("azul marinho").isNeutralOnly()).isTrue();
        assertThat(ColorClassifier.classify("azul claro").colorful()).containsExactly(AZUL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rosa neon", "azul bebê", "meninas rosa", "verde água", "amarelo fluorescente",
            "Rosa Claro", "verde musgo", "Amarelo Limão"})
    void modificadoresNaoMarcamEstampa(String color) {
        ColorProfile profile = ColorClassifier.classify(color);

        assertThat(profile.known()).isTrue();
        assertThat(profile.patterned()).as(color).isFalse();
    }

    @Test
    void sobraDePalavra_marcaEstampa() {
        ColorProfile panda = ColorClassifier.classify("amarelo panda");
        assertThat(panda.colorful()).containsExactly(AMARELO);
        assertThat(panda.patterned()).isTrue();

        ColorProfile xadrez = ColorClassifier.classify("xadrez laranja");
        assertThat(xadrez.colorful()).containsExactly(LARANJA);
        assertThat(xadrez.patterned()).isTrue();

        assertThat(ColorClassifier.classify("branco gatinha").patterned()).isTrue();
        assertThat(ColorClassifier.classify("poá rosa").patterned()).isTrue();
    }

    @Test
    void variacoesDeGrafia_caemNaFamiliaCerta() {
        assertThat(ColorClassifier.classify("verded").colorful()).containsExactly(VERDE);
        assertThat(ColorClassifier.classify("vinho").colorful()).containsExactly(VERMELHO);
        assertThat(ColorClassifier.classify("marsala").colorful()).containsExactly(VERMELHO);
        assertThat(ColorClassifier.classify("Salmão neon").colorful()).containsExactly(ROSA);
        assertThat(ColorClassifier.classify("pêssego").colorful()).containsExactly(ROSA);
        assertThat(ColorClassifier.classify("terracota").colorful()).containsExactly(LARANJA);
        assertThat(ColorClassifier.classify("vermelha").colorful()).containsExactly(VERMELHO);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "bananas", "tuti fruti", "estrelas", "camuflado"})
    void semCorReconhecida_ehDesconhecida(String color) {
        assertThat(ColorClassifier.classify(color).known()).isFalse();
    }
}
