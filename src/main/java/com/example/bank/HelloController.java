package com.example.bank;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Temporary demo for lesson 1. Lesson 5 replaces it with the real web adapter.
@RestController
class HelloController {

    private final String appName;

    HelloController(@Value("${spring.application.name}") String appName) {
        this.appName = appName;
    }

    @GetMapping("/hello")
    String hello() {
        return "Hello from " + appName;
    }
}
