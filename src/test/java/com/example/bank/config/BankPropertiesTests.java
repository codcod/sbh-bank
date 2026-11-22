package com.example.bank.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Currency;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.example.bank.TestcontainersConfiguration;

// No active profile: the values come from application.yml, except the one set inline here.
@SpringBootTest(properties = "bank.transfer.max-amount=42")
@Import(TestcontainersConfiguration.class)
class BankPropertiesTests {

    @Autowired
    BankProperties props;

    @Test
    void inlineTestPropertyBeatsApplicationYml() {
        assertThat(props.transfer().maxAmount()).isEqualByComparingTo("42");
    }

    @Test
    void yamlListIsConvertedToCurrencies() {
        assertThat(props.supportedCurrencies())
                .containsExactly(Currency.getInstance("EUR"), Currency.getInstance("USD"));
    }
}
