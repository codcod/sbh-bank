package com.example.bank.adapter.out.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

// Spring Data makes the implementation at startup.
interface AccountJpaRepository extends JpaRepository<AccountEntity, UUID> {
}
