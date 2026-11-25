package com.example.bank.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

// The HMAC secret that signs and checks the tokens. HS256 needs a key of at least 256 bits (32 ASCII characters).
// A short or missing secret stops the app at startup, instead of a 401 for every request later.
@ConfigurationProperties("bank.jwt")
@Validated
record JwtProperties(@NotBlank @Size(min = 32) String secret) {
}
