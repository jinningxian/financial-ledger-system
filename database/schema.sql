BEGIN;


-- CREATE TABLES

CREATE TABLE IF NOT EXISTS accounts (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_name VARCHAR(50) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS account_balances (
    account_id BIGINT NOT NULL REFERENCES accounts(id),

    currency_code CHAR(3) NOT NULL,
    opening_balance NUMERIC(28, 8) NOT NULL DEFAULT 0,
    ledger_balance NUMERIC(28, 8) NOT NULL DEFAULT 0,
    available_balance NUMERIC(28, 8) NOT NULL DEFAULT 0,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (account_id, currency_code),

    CHECK (opening_balance >= 0),
    CHECK(ledger_balance >= 0),
    CHECK(available_balance >= 0),
    CHECK(ledger_balance >= available_balance)
);

CREATE TABLE IF NOT EXISTS transactions (
    event_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    idempotency_key UUID NOT NULL,

    transaction_type VARCHAR(20) NOT NULL DEFAULT 'TRANSFER',

    original_event_id UUID REFERENCES transactions(event_id),

    sender_account_id BIGINT NOT NULL REFERENCES accounts(id),
    receiver_account_id BIGINT NOT NULL REFERENCES accounts(id),

    source_amount NUMERIC(28, 8) NOT NULL,
    source_currency_code CHAR(3) NOT NULL,

    exchange_rate NUMERIC(28, 12) NOT NULL,

    destination_amount NUMERIC(28, 8) NOT NULL,
    destination_currency_code CHAR(3) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    error_code VARCHAR(50) DEFAULT NULL,
    retry_count INT NOT NULL DEFAULT 0,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_transactions_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT uq_transactions_original_event_id UNIQUE (original_event_id),

    CONSTRAINT chk_transaction_type CHECK (
    (transaction_type = 'TRANSFER' AND original_event_id IS NULL)
    OR
    (transaction_type = 'REVERSAL' AND original_event_id IS NOT NULL)
    ),
    CONSTRAINT chk_reversal_not_self CHECK (original_event_id <> event_id),

    CHECK(sender_account_id <> receiver_account_id),
    CHECK(source_amount > 0),
    CHECK(destination_amount > 0),
    CHECK(exchange_rate > 0),
    CHECK(retry_count >= 0),

    CHECK(status IN ('PENDING', 'COMPLETED', 'FAILED', 'PROCESSING', 'CANCELLED'))
);

CREATE TABLE IF NOT EXISTS held_balance (

    event_id UUID PRIMARY KEY REFERENCES transactions(event_id),

    sender_account_id BIGINT NOT NULL,

    amount NUMERIC(28, 8) NOT NULL,
    sender_currency_code CHAR(3) NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'HELD',

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    FOREIGN KEY (sender_account_id, sender_currency_code) REFERENCES account_balances(account_id, currency_code),

    CHECK(amount > 0),
    CHECK(status IN ('HELD', 'RELEASED', 'CAPTURED'))
);


CREATE TABLE IF NOT EXISTS monthly_balance_snapshots (

    account_id BIGINT NOT NULL,
    currency_code CHAR(3) NOT NULL,

    snapshot_year INT NOT NULL,
    snapshot_month INT NOT NULL,

    closing_ledger_balance NUMERIC(28, 8) NOT NULL,
    closing_available_balance NUMERIC(28, 8) NOT NULL,

    snapshot_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (account_id, currency_code, snapshot_year, snapshot_month),
    FOREIGN KEY (account_id, currency_code) REFERENCES account_balances (account_id, currency_code),

    CHECK (snapshot_year BETWEEN 1 AND 9999),
    CHECK (snapshot_month BETWEEN 1 AND 12),
    CHECK (closing_ledger_balance >= 0),
    CHECK (closing_available_balance >= 0),
    CHECK (closing_ledger_balance >= closing_available_balance)
);
-- CREATE INDEX

CREATE INDEX IF NOT EXISTS idx_transactions_sender_account
ON transactions(sender_account_id);

CREATE INDEX IF NOT EXISTS idx_transactions_receiver_account
ON transactions(receiver_account_id);

CREATE INDEX IF NOT EXISTS idx_transactions_status
ON transactions(status);

CREATE INDEX IF NOT EXISTS idx_held_balance_sender_account
ON held_balance(sender_account_id, sender_currency_code)
WHERE status = 'HELD';

CREATE INDEX IF NOT EXISTS idx_monthly_snapshots_period
ON monthly_balance_snapshots (snapshot_year, snapshot_month);

COMMIT;