-- The history of an account. seq keeps the order: 0, 1, 2, ...
CREATE TABLE transactions (
    account_id    uuid           NOT NULL REFERENCES accounts (id),
    seq           integer        NOT NULL,
    type          varchar(20)    NOT NULL,
    amount        numeric(19, 4) NOT NULL,
    balance_after numeric(19, 4) NOT NULL,
    at            timestamptz    NOT NULL,
    PRIMARY KEY (account_id, seq)
);
