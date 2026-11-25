package com.example.bank.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.example.bank.application.port.in.TransferMoneyUseCase;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.Money;

@WebMvcTest(TransferController.class)
@Import(SecurityConfig.class)
class TransferControllerTests {

    @Autowired MockMvcTester mvc;

    @MockitoBean TransferMoneyUseCase transferMoney;

    @Test
    void transferReturns204AndCallsThePort() {
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();

        assertThat(mvc.post().uri("/transfers").with(jwt().jwt(token -> token.subject("alice")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"from": "%s", "to": "%s", "amount": 40, "currency": "EUR"}
                        """.formatted(from, to)))
                .hasStatus(HttpStatus.NO_CONTENT);

        verify(transferMoney).transfer(new TransferMoneyUseCase.Command(
                new AccountId(from), new AccountId(to), Money.of("40", "EUR"), "alice"));
    }
}
