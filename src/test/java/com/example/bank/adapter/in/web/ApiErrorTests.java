package com.example.bank.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.Currency;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.example.bank.application.AccountNotFoundException;
import com.example.bank.application.UnsupportedCurrencyException;
import com.example.bank.application.port.in.DepositUseCase;
import com.example.bank.application.port.in.GetAccountQuery;
import com.example.bank.application.port.in.OpenAccountUseCase;
import com.example.bank.application.port.in.TransferMoneyUseCase;
import com.example.bank.application.port.in.WithdrawUseCase;
import com.example.bank.domain.AccountId;
import com.example.bank.domain.InsufficientFundsException;
import com.example.bank.domain.Money;

// One test for each error that the API can return. @WebMvcTest also loads @RestControllerAdvice beans,
// so ApiExceptionHandler is active here, although no test names it.
@WebMvcTest({AccountController.class, TransferController.class})
@Import(SecurityConfig.class)
class ApiErrorTests {

    static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;
    static final UUID ID = UUID.randomUUID();

    @Autowired MockMvcTester mvc;

    @MockitoBean OpenAccountUseCase openAccount;
    @MockitoBean DepositUseCase deposit;
    @MockitoBean WithdrawUseCase withdraw;
    @MockitoBean GetAccountQuery getAccount;
    @MockitoBean TransferMoneyUseCase transferMoney;

    // All requests come from an authenticated user. AccountControllerTests checks the 401 without a token.
    MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).with(jwt()).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    MvcTestResult get(String uri, Object... vars) {
        return mvc.get().uri(uri, vars).with(jwt()).exchange();
    }

    @Test
    void missingFieldsAre400WithFieldErrorsAndNeverReachThePort() {
        MvcTestResult result = post("/accounts", "{}");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentTypeCompatibleWith(PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray()
                .containsExactly("currency");
        verifyNoInteractions(openAccount);
    }

    @Test
    void negativeAmountIs400() {
        assertThat(post("/accounts/" + ID + "/deposits", """
                {"amount": -5, "currency": "EUR"}"""))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].field").isEqualTo("amount");
    }

    @Test
    void unreadableJsonIs400Problem() {
        assertThat(post("/accounts", "{not json"))
                .hasStatus(HttpStatus.BAD_REQUEST).hasContentTypeCompatibleWith(PROBLEM_JSON);
    }

    @Test
    void malformedIdIs400Problem() {
        assertThat(get("/accounts/nope"))
                .hasStatus(HttpStatus.BAD_REQUEST).hasContentTypeCompatibleWith(PROBLEM_JSON);
    }

    @Test
    void unknownAccountIs404() {
        AccountId id = new AccountId(ID);
        given(getAccount.getAccount(any(), any())).willThrow(new AccountNotFoundException(id));

        assertThat(get("/accounts/{id}", ID))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson().isLenientlyEqualTo("""
                        {"status": 404, "title": "Not Found", "detail": "Account %s not found", "instance": "/accounts/%s"}
                        """.formatted(ID, ID));
    }

    @Test
    void domainRuleViolationIs422() {
        willThrow(new InsufficientFundsException(new AccountId(ID), Money.of("60", "EUR"), Money.of("1000", "EUR")))
                .given(withdraw).withdraw(any());

        assertThat(post("/accounts/" + ID + "/withdrawals", """
                {"amount": 1000, "currency": "EUR"}"""))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson().isLenientlyEqualTo("""
                        {"title": "Business rule violated", "detail": "Account %s has 60.00 EUR, cannot take 1000.00 EUR"}
                        """.formatted(ID));
    }

    @Test
    void unsupportedCurrencyIs422() {
        given(openAccount.open(any())).willThrow(
                new UnsupportedCurrencyException(Currency.getInstance("CHF"), List.of(Currency.getInstance("EUR"))));

        assertThat(post("/accounts", """
                {"currency": "CHF"}"""))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void concurrentChangeIs409() {
        willThrow(new OptimisticLockingFailureException("Row was updated by another transaction"))
                .given(deposit).deposit(any());

        assertThat(post("/accounts/" + ID + "/deposits", """
                {"amount": 10, "currency": "EUR"}"""))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.detail").isEqualTo("The account was changed by a different request. Try again.");
    }

    @Test
    void tooManyDecimalsIs400() {
        // Bean Validation passes (positive, not null); Money's constructor rejects it.
        assertThat(post("/accounts/" + ID + "/deposits", """
                {"amount": 10.005, "currency": "EUR"}"""))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.detail").asString().contains("Too many decimals");
    }

    @Test
    void unexpectedErrorIs500WithoutLeakingDetails() {
        willThrow(new IllegalStateException("db password is hunter2")).given(transferMoney).transfer(any());

        MvcTestResult result = post("/transfers", """
                {"from": "%s", "to": "%s", "amount": 1, "currency": "EUR"}""".formatted(ID, UUID.randomUUID()));

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson().extractingPath("$.detail").isEqualTo("Unexpected error");
        assertThat(result).bodyText().doesNotContain("hunter2");
    }
}
