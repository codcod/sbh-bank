package com.example.bank.domain;

// A business rule said no. Lesson 6 maps every subclass to an HTTP error.
// Invalid input (null, blank owner, negative Money) stays a plain IllegalArgumentException.
public abstract class DomainException extends RuntimeException {

    protected DomainException(String message) {
        super(message);
    }
}
