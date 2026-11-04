package com.example.bank.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void scaleIsNormalizedSoEqualsWorks() {
        assertThat(Money.of("10", "EUR")).isEqualTo(Money.of("10.00", "EUR"));
        assertThat(Money.of("10", "EUR").amount()).hasToString("10.00");
    }

    @Test
    void currencyDecidesTheScale() {
        assertThat(Money.of("500", "JPY")).hasToString("500 JPY");
        assertThatThrownBy(() -> Money.of("1.5", "JPY"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Too many decimals");
    }

    @Test
    void refusesToRoundSilently() {
        assertThatThrownBy(() -> Money.of("10.005", "EUR")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cannotBeNegative() {
        assertThatThrownBy(() -> Money.of("-1", "EUR")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.of("1", "EUR").minus(Money.of("2", "EUR")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void arithmetic() {
        assertThat(Money.of("10.50", "EUR").plus(Money.of("0.50", "EUR"))).isEqualTo(Money.of("11", "EUR"));
        assertThat(Money.of("10", "EUR").minus(Money.of("10", "EUR"))).isEqualTo(Money.of("0", "EUR"));
        assertThat(Money.of("1", "EUR").isLessThan(Money.of("2", "EUR"))).isTrue();
    }

    @Test
    void currenciesDontMix() {
        assertThatThrownBy(() -> Money.of("1", "EUR").plus(Money.of("1", "USD")))
                .isInstanceOf(CurrencyMismatchException.class)
                .hasMessage("Expected EUR but got USD");
    }
}
