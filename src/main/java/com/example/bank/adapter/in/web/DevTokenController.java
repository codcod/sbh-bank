package com.example.bank.adapter.in.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Dev only: a token for any user name, without a password. Outside the dev profile, this bean does not exist.
@Profile("dev")
@RestController
class DevTokenController {

    private final JwtEncoder encoder;
    private final Clock clock;

    DevTokenController(JwtProperties properties, Clock clock) {
        this.encoder = NimbusJwtEncoder.withSecretKey(SecurityConfig.key(properties.secret())).build();
        this.clock = clock;
    }

    @PostMapping("/dev/token")
    String token(@RequestParam String sub) {
        Instant now = Instant.now(clock);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(sub)
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofHours(1)))
                .build();
        return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }
}
