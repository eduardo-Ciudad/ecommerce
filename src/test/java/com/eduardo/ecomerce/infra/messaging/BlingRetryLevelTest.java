package com.eduardo.ecomerce.infra.messaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class BlingRetryLevelTest {

    @ParameterizedTest
    @CsvSource({
            "0, THIRTY_SECONDS",
            "1, TWO_MINUTES",
            "2, TEN_MINUTES",
            "3, THIRTY_MINUTES"
    })
    void forAttempt_dentroDoLimite_devolveONivelDaTentativa(int attempt, BlingRetryLevel expected) {
        assertThat(BlingRetryLevel.forAttempt(attempt)).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 4, 50})
    void forAttempt_foraDoLimite_devolveVazio(int attempt) {
        assertThat(BlingRetryLevel.forAttempt(attempt)).isEmpty();
    }

    @Test
    void primeiroNivel_mantemAFilaQueJaExisteEmProducao() {
        BlingRetryLevel level = BlingRetryLevel.THIRTY_SECONDS;

        assertThat(level.queue()).isEqualTo("bling.order-sync.retry");
        assertThat(level.routingKey()).isEqualTo("bling.order-sync");
        assertThat(level.ttlMs()).isEqualTo(30_000);
    }

    @Test
    void niveis_temEsperasCrescentes() {
        assertThat(BlingRetryLevel.values())
                .extracting(BlingRetryLevel::ttlMs)
                .containsExactly(30_000, 120_000, 600_000, 1_800_000);
    }

    @Test
    void niveis_temFilaERoutingKeyUnicas() {
        assertThat(BlingRetryLevel.values()).extracting(BlingRetryLevel::queue).doesNotHaveDuplicates();
        assertThat(BlingRetryLevel.values()).extracting(BlingRetryLevel::routingKey).doesNotHaveDuplicates();
    }
}