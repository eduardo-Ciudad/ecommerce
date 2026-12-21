package com.eduardo.ecomerce.domain.outfit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OutfitMatcherTest {

    private static ColorProfile c(String color) {
        return ColorClassifier.classify(color);
    }

    @Test
    void duasCoresFortesSemFamiliaEmComum_naoCombinam() {
        assertThat(OutfitMatcher.score(c("amarelo"), c("pink"), false)).isEqualTo(OutfitMatcher.NO_MATCH);
        assertThat(OutfitMatcher.score(c("amarelo"), c("pink"), true)).isEqualTo(OutfitMatcher.NO_MATCH);
    }

    @Test
    void candidataNeutra_combinaComPecaColorida() {
        assertThat(OutfitMatcher.score(c("amarelo"), c("off white"), false)).isEqualTo(OutfitMatcher.NEUTRAL);
    }

    @Test
    void pecaVistaNeutra_aceitaCandidataColorida() {
        assertThat(OutfitMatcher.score(c("preto"), c("vermelho"), false)).isEqualTo(OutfitMatcher.COMPATIBLE);
    }

    @Test
    void familiaEmComum_combina() {
        assertThat(OutfitMatcher.score(c("rosa e azul"), c("azul"), false)).isEqualTo(OutfitMatcher.COMPATIBLE);
    }

    @Test
    void mesmaMarcaComFamiliaEmComum_ganhaMaiorPontuacao() {
        assertThat(OutfitMatcher.score(c("rosa"), c("rosa neon"), true)).isEqualTo(OutfitMatcher.SAME_BRAND);
        assertThat(OutfitMatcher.SAME_BRAND).isGreaterThan(OutfitMatcher.NEUTRAL);
        assertThat(OutfitMatcher.NEUTRAL).isGreaterThan(OutfitMatcher.COMPATIBLE);
    }

    @Test
    void duasEstampadas_naoCombinam() {
        assertThat(OutfitMatcher.score(c("amarelo panda"), c("branco gatinha"), false)).isEqualTo(OutfitMatcher.NO_MATCH);
    }

    @Test
    void estampadaComNeutraLisa_combina() {
        assertThat(OutfitMatcher.score(c("amarelo panda"), c("cinza"), false)).isEqualTo(OutfitMatcher.NEUTRAL);
    }

    @Test
    void candidataDesconhecida_nuncaEhSugerida() {
        assertThat(OutfitMatcher.score(c("preto"), c("bananas"), false)).isEqualTo(OutfitMatcher.NO_MATCH);
        assertThat(OutfitMatcher.score(c("preto"), c(null), true)).isEqualTo(OutfitMatcher.NO_MATCH);
    }

    @Test
    void pecaVistaDesconhecida_soAceitaNeutra() {
        assertThat(OutfitMatcher.score(c(""), c("branco"), false)).isEqualTo(OutfitMatcher.NEUTRAL);
        assertThat(OutfitMatcher.score(c(""), c("verde"), false)).isEqualTo(OutfitMatcher.NO_MATCH);
    }
}
