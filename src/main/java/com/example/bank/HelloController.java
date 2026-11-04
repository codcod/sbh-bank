package com.example.bank;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.bank.config.BankProperties;

// Temporary demo for lessons 1 and 2. Lesson 5 replaces it with the real web adapter.
@RestController
class HelloController {

    private final String appName;
    private final BankProperties bankProperties;

    HelloController(@Value("${spring.application.name}") String appName, BankProperties bankProperties) {
        this.appName = appName;
        this.bankProperties = bankProperties;
    }

    @GetMapping("/hello")
    String hello() {
        return "Hello from " + appName;
    }

    // Shows the bound bank.* properties, so you can see profiles and environment variables change them.
    @GetMapping("/config")
    BankProperties config() {
        return bankProperties;
    }
}
