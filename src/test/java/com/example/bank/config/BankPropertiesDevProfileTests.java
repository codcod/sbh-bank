package com.example.bank.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.example.bank.TestcontainersConfiguration;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("dev")
class BankPropertiesDevProfileTests {

    @Autowired
    BankProperties props;

    @Test
    void devProfileOverridesDefault() {
        assertThat(props.transfer().maxAmount()).isEqualByComparingTo("1000000");
    }

    @Test
    void keysMissingFromProfileFileFallBackToApplicationYml() {
        assertThat(props.supportedCurrencies()).hasSize(2);
    }
}
