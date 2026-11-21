package com.example.bank.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// ApplicationContextRunner starts a very small context with only the configuration you give it.
// It is much faster than @SpringBootTest, and a failed startup is a result to assert on, not a crashed test.
// Spring Boot uses it to test its own auto-configuration.
class BankPropertiesValidationTest {

    @EnableConfigurationProperties(BankProperties.class)
    static class Config {
    }

    ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

    @Test
    void validConfigStarts() {
        runner.withPropertyValues("bank.transfer.max-amount=100", "bank.supported-currencies=EUR")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(BankProperties.class));
    }

    @Test
    void missingMaxAmountFailsAtStartup() {
        runner.withPropertyValues("bank.supported-currencies=EUR")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("transfer"));
    }

    @Test
    void negativeMaxAmountFailsAtStartup() {
        runner.withPropertyValues("bank.transfer.max-amount=-1", "bank.supported-currencies=EUR")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("must be greater than 0"));
    }
}
