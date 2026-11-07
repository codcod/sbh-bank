package com.example.bank;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@ConfigurationPropertiesScan // registers every @ConfigurationProperties class in this package and below
public class BankApplication {

    public static void main(String[] args) {
        SpringApplication.run(BankApplication.class, args);
    }

    // The current time as a bean. Services call Instant.now(clock), so tests can use Clock.fixed(...).
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

}
