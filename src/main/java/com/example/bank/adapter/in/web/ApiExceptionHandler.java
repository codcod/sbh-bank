package com.example.bank.adapter.in.web;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.example.bank.application.AccountNotFoundException;
import com.example.bank.application.UnsupportedCurrencyException;
import com.example.bank.domain.DomainException;

// Turns every exception into an RFC 9457 problem response (Content-Type: application/problem+json).
// The parent class gives ProblemDetail bodies for Spring MVC's own errors too: unreadable JSON, type mismatch,
// validation, 405, 415 and more. The handlers below add the exceptions of this app.
// Status codes are HTTP knowledge, so this mapping is in the web adapter. The domain knows no status codes.
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    // 404: the resource does not exist.
    @ExceptionHandler(AccountNotFoundException.class)
    ProblemDetail notFound(AccountNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    // 422: the request is well-formed, but a business rule says no.
    @ExceptionHandler({DomainException.class, UnsupportedCurrencyException.class})
    ProblemDetail ruleViolated(RuntimeException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("Business rule violated");
        return problem;
    }

    // 409: a different request changed the same account at the same time. The client can send it again.
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail conflict(OptimisticLockingFailureException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The account was changed by a different request. Try again.");
    }

    // 400: input that the domain rejects as invalid, such as 10.005 EUR or a transfer to the same account.
    // Shortcut: every IllegalArgumentException becomes a 400, so a real bug that throws one looks like a
    // client error. Add a dedicated exception type for input errors if that becomes a problem.
    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalidInput(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    // 500: anything unexpected. Log it with the stack trace, and send no internal details to the client.
    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception e) {
        log.error("Unexpected error", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
    }

    // Bean Validation failures (@Valid on a request body): add which fields failed, and why.
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problem = e.getBody();   // Spring already made the 400 ProblemDetail
        List<Map<String, String>> errors = e.getBindingResult().getFieldErrors().stream()
                .map(fe -> Map.of("field", fe.getField(), "message", String.valueOf(fe.getDefaultMessage())))
                .toList();
        problem.setProperty("errors", errors);
        return handleExceptionInternal(e, problem, headers, status, request);
    }
}
