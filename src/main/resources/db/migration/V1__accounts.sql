CREATE TABLE accounts (
    id       uuid           PRIMARY KEY,
    owner    varchar(100)   NOT NULL,
    currency varchar(3)     NOT NULL,
    balance  numeric(19, 4) NOT NULL CHECK (balance >= 0),
    version  bigint         NOT NULL
);
