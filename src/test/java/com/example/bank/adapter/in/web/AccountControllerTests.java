package com.example.bank.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.time.Instant;
import java.util.Currency;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.example.bank.application.port.in.DepositUseCase;
import com.example.bank.application.port.in.GetAccountQuery;
import com.example.bank.application.port.in.OpenAccountUseCase;
import com.example.bank.application.port.in.WithdrawUseCase;
import com.example.bank.domain.Account;
import com.example.bank.domain.Money;

// Slice test: starts only the web layer (this controller, Jackson, MockMvc). No services, no adapters.
// The ports are Mockito mocks. The question here is: does HTTP become the right port call, and the result
// the right JSON? Other tests cover the business logic.
// @WebMvcTest does not load @Configuration classes. Without the import, Boot's default security applies.
@WebMvcTest(AccountController.class)
@Import(SecurityConfig.class)
class AccountControllerTests {

    static final Currency EUR = Currency.getInstance("EUR");

    @Autowired MockMvcTester mvc;

    @MockitoBean OpenAccountUseCase openAccount;
    @MockitoBean DepositUseCase deposit;
    @MockitoBean WithdrawUseCase withdraw;
    @MockitoBean GetAccountQuery getAccount;

    Account alice = Account.open("alice", EUR);

    // A request as the user alice. jwt() puts an authenticated token into the request. No real JWT, no signature.
    static JwtRequestPostProcessor asAlice() {
        return jwt().jwt(token -> token.subject("alice"));
    }

    @Test
    void openReturns201WithLocation() {
        given(openAccount.open(any())).willReturn(alice.id());
        given(getAccount.getAccount(alice.id(), "alice")).willReturn(alice);

        MvcTestResult result = mvc.post().uri("/accounts").with(asAlice())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"currency": "EUR"}
                        """)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.CREATED)
                .hasHeader("Location", "/accounts/" + alice.id());
        assertThat(result).bodyJson().extractingPath("$.owner").isEqualTo("alice");
        // Records have value equality, so the test can verify the exact command that the controller built.
        // The owner comes from the token. The body has no owner.
        verify(openAccount).open(new OpenAccountUseCase.Command("alice", EUR));
    }

    @Test
    void getMapsTheDomainAccountToJson() {
        alice.deposit(Money.of("100", "EUR"), Instant.parse("2026-11-01T10:00:00Z"));
        given(getAccount.getAccount(alice.id(), "alice")).willReturn(alice);

        MvcTestResult result = mvc.get().uri("/accounts/{id}", alice.id().value()).with(asAlice()).exchange();

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "owner": "alice",
                  "currency": "EUR",
                  "transactions": [{"type": "DEPOSIT", "at": "2026-11-01T10:00:00Z"}]
                }
                """);
        // The raw text proves BigDecimal keeps its scale on the wire: 100.00, not 100 or 100.0.
        assertThat(result).bodyText().contains("\"balance\":100.00");
    }

    @Test
    void depositTranslatesBodyIntoCommand() {
        given(getAccount.getAccount(alice.id(), "alice")).willReturn(alice);

        MvcTestResult result = mvc.post().uri("/accounts/{id}/deposits", alice.id().value()).with(asAlice())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount": 25.5, "currency": "EUR"}
                        """)
                .exchange();

        assertThat(result).hasStatusOk();
        verify(deposit).deposit(new DepositUseCase.Command(alice.id(), Money.of("25.50", "EUR"), "alice"));
    }

    @Test
    void malformedIdIs400AndNeverReachesThePort() {
        MvcTestResult result = mvc.get().uri("/accounts/not-a-uuid").with(asAlice()).exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(getAccount);
    }

    @Test
    void unknownCurrencyCodeIs400() {
        MvcTestResult result = mvc.post().uri("/accounts").with(asAlice())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"currency": "XYZ"}
                        """)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(openAccount);
    }

    @Test
    void withoutTokenIs401AndNeverReachesThePort() {
        MvcTestResult result = mvc.get().uri("/accounts/{id}", alice.id().value()).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result.getResponse().getHeader("WWW-Authenticate")).startsWith("Bearer");
        verifyNoInteractions(getAccount);
    }
}
