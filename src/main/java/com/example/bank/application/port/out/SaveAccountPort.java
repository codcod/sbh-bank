package com.example.bank.application.port.out;

import com.example.bank.domain.Account;

public interface SaveAccountPort {

    // Insert or update.
    void save(Account account);
}
