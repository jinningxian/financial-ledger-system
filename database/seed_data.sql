BEGIN;

INSERT INTO accounts (account_name)
VALUES
    ('Account A'),
    ('Account B'),
    ('Account C'),
    ('Account D'),
    ('Account E'),
    ('Account F'),
    ('Account G');

INSERT INTO account_balances (account_id, currency_code,
opening_balance, ledger_balance, available_balance)
VALUES
    (1, 'EUR', 2000.00, 2000.00, 2000.00),
    (1, 'GBP', 1000.00, 1000.00, 1000.00),

    (2, 'SGD', 5000.00, 5000.00, 5000.00),
    (2, 'USD', 3000.00, 3000.00, 3000.00),
    (2, 'JPY', 500000.00, 500000.00, 500000.00),

    (3, 'SGD', 100.00, 100.00, 100.00),
    (3, 'USD', 10000.00, 10000.00, 10000.00),

    (4, 'SGD', 2000.00, 2000.00, 2000.00),

    (6, 'SGD', 1000.12345678, 1000.12345678, 1000.12345678),
    (6, 'USD', 500.87654321, 500.87654321, 500.87654321),

    (7, 'USD', 3500.00, 3500.00, 3500.00),
    (7, 'EUR', 1750.00, 1750.00, 1750.00);



-- INSERT SAMPLE COMPLETED TRANSACTION

INSERT INTO transactions (
    event_id,
    idempotency_key,
    transaction_type,
    original_event_id,
    sender_account_id,
    receiver_account_id,
    source_amount,
    source_currency_code,
    exchange_rate,
    destination_amount,
    destination_currency_code,
    status,
    error_code,
    retry_count
)
VALUES (
    '10000000-0000-4000-8000-000000000001',
    '20000000-0000-4000-8000-000000000001',
    'TRANSFER',
    NULL,
    2,
    3,
    100.00000000,
    'SGD',
    1.000000000000,
    100.00000000,
    'SGD',
    'COMPLETED',
    NULL,
    0
);


-- INSERT SAMPLE HELD BALANCE

INSERT INTO held_balance (
    event_id,
    sender_account_id,
    amount,
    sender_currency_code,
    status
)
VALUES (
    '10000000-0000-4000-8000-000000000001',
    2,
    100.00000000,
    'SGD',
    'CAPTURED'
);


-- UPDATE SENDER BALANCE

UPDATE account_balances
SET
    ledger_balance = ledger_balance - 100,
    available_balance = available_balance - 100,
    updated_at = CURRENT_TIMESTAMP
WHERE account_id = 2
AND currency_code = 'SGD';


-- UPDATE RECEIVER BALANCE

UPDATE account_balances
SET
    ledger_balance = ledger_balance + 100,
    available_balance = available_balance + 100,
    updated_at = CURRENT_TIMESTAMP
WHERE account_id = 3
AND currency_code = 'SGD';

COMMIT;
