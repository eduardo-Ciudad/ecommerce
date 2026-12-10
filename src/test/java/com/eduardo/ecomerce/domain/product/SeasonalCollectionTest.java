package com.eduardo.ecomerce.domain.product;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SeasonalCollectionTest {

    @Test
    void fromParamIgnoraMaiusculaEEspacos() {
        assertThat(SeasonalCollection.fromParam("natal")).isEqualTo(SeasonalCollection.NATAL);
        assertThat(SeasonalCollection.fromParam(" NATAL ")).isEqualTo(SeasonalCollection.NATAL);
        assertThat(SeasonalCollection.fromParam("Natal")).isEqualTo(SeasonalCollection.NATAL);
    }

    @Test
    void fromParamDevolveNullParaVazioOuDesconhecido() {
        assertThat(SeasonalCollection.fromParam(null)).isNull();
        assertThat(SeasonalCollection.fromParam("  ")).isNull();
        assertThat(SeasonalCollection.fromParam("pascoa")).isNull();
    }

    @Test
    void fromTokensAtivaComPalavraGatilho() {
        assertThat(SeasonalCollection.fromTokens(List.of("natal"))).isEqualTo(SeasonalCollection.NATAL);
        assertThat(SeasonalCollection.fromTokens(List.of("pijama", "natal"))).isEqualTo(SeasonalCollection.NATAL);
        assertThat(SeasonalCollection.fromTokens(List.of("natalino"))).isEqualTo(SeasonalCollection.NATAL);
    }

    @Test
    void fromTokensNaoAtivaComPalavraParecidaOuComum() {
        assertThat(SeasonalCollection.fromTokens(List.of("natalia"))).isNull();
        assertThat(SeasonalCollection.fromTokens(List.of("vestido"))).isNull();
        assertThat(SeasonalCollection.fromTokens(List.of())).isNull();
        assertThat(SeasonalCollection.fromTokens(null)).isNull();
    }

    @Test
    void remainingTokensTiraGatilhoEEnchimento() {
        assertThat(SeasonalCollection.NATAL.remainingTokens(List.of("roupa", "natal"))).isEmpty();
        assertThat(SeasonalCollection.NATAL.remainingTokens(List.of("look", "natal"))).isEmpty();
        assertThat(SeasonalCollection.NATAL.remainingTokens(List.of("pijama", "natal"))).containsExactly("pijama");
    }

    @Test
    void padroesCabemNosSlotsDaQuery() {
        for (SeasonalCollection collection : SeasonalCollection.values()) {
            assertThat(collection.getColorPatterns()).hasSizeLessThanOrEqualTo(SeasonalCollection.MAX_COLOR_PATTERNS);
            assertThat(collection.getNamePatterns()).hasSizeLessThanOrEqualTo(SeasonalCollection.MAX_NAME_PATTERNS);
        }
    }

    @Test
    void natalNaoUsaRenaParaNaoPegarMorenaOuSerena() {
        assertThat(SeasonalCollection.NATAL.getNamePatterns()).doesNotContain("%rena%");
    }
}
