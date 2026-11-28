# Database

This document covers the SQL scripts, the schema design (every column) and some SQL queries for checking
the data. Back to the [README](../README.md).

## 1. SQL Scripts

| Script | Purpose |
|---|---|
| `database/create_database.sql` | Creates `financial_ledger` and sets its time zone to `Asia/Singapore` |
| `database/schema.sql` | Tables, constraints and indexes |
| `database/seed_data.sql` | Sample accounts and balances, plus one completed transfer |
| `database/test_database.sql` | Creates `financial_ledger_test`, which the integration tests use |

Application database:

```powershell
psql -U postgres -f database/create_database.sql
psql -U postgres -d financial_ledger -f database/schema.sql
psql -U postgres -d financial_ledger -f database/seed_data.sql
```

Test database. Initialize it with the schema and seed data before running integration tests. It must not contain existing monthly snapshots for the tested period.

It must not already contain monthly snapshots:

```powershell
psql -U postgres -f database/test_database.sql
psql -U postgres -d postgres -c "ALTER DATABASE financial_ledger_test SET timezone TO 'Asia/Singapore';"
psql -U postgres -d financial_ledger_test -f database/schema.sql
psql -U postgres -d financial_ledger_test -f database/seed_data.sql
```

Hibernate runs with `ddl-auto: validate`, so `schema.sql` is the source of truth and must be applied
before the application starts.

## 2. Design Overview

- Money is stored as `NUMERIC(28,8)` (20 integer digits, 8 decimal places) and handled as `BigDecimal` in Java. No floating point is used.
- Exchange rates are `NUMERIC(28,12)`. Currency codes are ISO 4217 `CHAR(3)`.
- An account holds no money directly. Each currency has its own row in `account_balances`.
- Completed financial transactions are treated as immutable. A reversal creates a new transaction rather than modifying the original transaction.
- Important rules are also enforced by the database with `CHECK`, `UNIQUE` and `FK` constraints: no negative balances, one transaction per idempotency key, and at most one reversal per transfer.

```mermaid
erDiagram
    accounts ||--o{ account_balances : "one per currency"
    accounts ||--o{ transactions : "sender / receiver"
    transactions |o--o| transactions : "reversed by"
    transactions ||--o| held_balance : "reserves funds"
    account_balances ||--o{ held_balance : "funds held from"
    account_balances ||--o{ monthly_balance_snapshots : "closes month as"
```

## 3. Tables

### 3.1 `accounts`

| Column | Type | Constraints | Description |
|---|---|---|---|
| `id` | `BIGINT` identity | PK | Account ID used by the API |
| `account_name` | `VARCHAR(50)` | NOT NULL | Display name |
| `created_at` | `TIMESTAMP` | NOT NULL, default now | When the account was created |
| `updated_at` | `TIMESTAMP` | NOT NULL, default now | When the account was last modified |

### 3.2 `account_balances`

Primary key: `(account_id, currency_code)`.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `account_id` | `BIGINT` | PK, FK → `accounts` | Account that owns the balance |
| `currency_code` | `CHAR(3)` | PK | Currency of this balance |
| `opening_balance` | `NUMERIC(28,8)` | `>= 0`, default 0 | Starting amount. Transfers never change it. It is the baseline for verification and reconciliation |
| `ledger_balance` | `NUMERIC(28,8)` | `>= 0` | Balance after all completed movements |
| `available_balance` | `NUMERIC(28,8)` | `>= 0`, `<= ledger_balance` | Spendable balance (ledger − active holds). The insufficient-funds check uses this column |
| `created_at` | `TIMESTAMP` | default now | When this currency balance was opened. A balance opened after a month's cutoff is excluded from that month |
| `updated_at` | `TIMESTAMP` | default now | Time of the last balance movement |

### 3.3 `transactions`

| Column | Type | Constraints | Description |
|---|---|---|---|
| `event_id` | `UUID` | PK | Transaction ID returned to the client |
| `idempotency_key` | `UUID` | NOT NULL, UNIQUE | The client's `Idempotency-Key`. One key produces at most one transaction |
| `transaction_type` | `VARCHAR(20)` | `TRANSFER` / `REVERSAL` | Kind of movement |
| `original_event_id` | `UUID` | FK → `transactions`, UNIQUE, `<> event_id` | The reversed transaction. Must be `NULL` for a transfer and set for a reversal. The unique constraint allows only one reversal per transfer |
| `sender_account_id` | `BIGINT` | FK → `accounts`, `<> receiver_account_id` | Account debited |
| `receiver_account_id` | `BIGINT` | FK → `accounts` | Account credited |
| `source_amount` | `NUMERIC(28,8)` | `> 0` | Amount taken from the sender |
| `source_currency_code` | `CHAR(3)` | NOT NULL | Currency taken from the sender |
| `exchange_rate` | `NUMERIC(28,12)` | `> 0` | Applied rate (1 source unit = rate destination units). `1` for the same currency |
| `destination_amount` | `NUMERIC(28,8)` | `> 0` | Amount given to the receiver: source × rate, rounded `HALF_EVEN` to 8 decimal places |
| `destination_currency_code` | `CHAR(3)` | NOT NULL | Currency given to the receiver |
| `status` | `VARCHAR(20)` | `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, `CANCELLED` | Failures roll back, so today only `COMPLETED` rows are saved. `FAILED` and `CANCELLED` are reserved |
| `error_code` | `VARCHAR(50)` | nullable | Reserved for the failure reason. Always `NULL` today |
| `retry_count` | `INT` | `>= 0`, default 0 | Reserved for retry processing. Always 0 today |
| `created_at` | `TIMESTAMP` | default now | Request time. History is ordered by this column |
| `updated_at` | `TIMESTAMP` | default now | Last status change. For a `COMPLETED` row, this is the posting time used by reconciliation |

### 3.4 `held_balance`

| Column | Type | Constraints | Description |
|---|---|---|---|
| `event_id` | `UUID` | PK, FK → `transactions` | Transaction that created the hold (1:1) |
| `sender_account_id` | `BIGINT` | FK `(sender_account_id, sender_currency_code)` → `account_balances` | Account whose funds are reserved |
| `sender_currency_code` | `CHAR(3)` | part of that FK | Currency of the reserved funds |
| `amount` | `NUMERIC(28,8)` | `> 0` | Reserved amount; equals `source_amount` |
| `status` | `VARCHAR(20)` | `HELD` / `CAPTURED` / `RELEASED` | `HELD` reduces the available balance. `CAPTURED` means deducted from the ledger balance. `RELEASED` is reserved for a future cancel flow |
| `created_at` | `TIMESTAMP` | default now | When the funds were reserved |
| `updated_at` | `TIMESTAMP` | default now | When the hold's status last changed |

### 3.5 `monthly_balance_snapshots`

Primary key: `(account_id, currency_code, snapshot_year, snapshot_month)`. This allows one snapshot per
balance per month.

| Column | Type | Constraints | Description |
|---|---|---|---|
| `account_id` | `BIGINT` | PK, FK `(account_id, currency_code)` → `account_balances` | Account |
| `currency_code` | `CHAR(3)` | PK, part of that FK | Currency |
| `snapshot_year` | `INT` | PK, 1–9999 | Year of the accounting period |
| `snapshot_month` | `INT` | PK, 1–12 | Month of the accounting period |
| `closing_ledger_balance` | `NUMERIC(28,8)` | `>= 0` | Ledger balance at the cutoff (00:00 SGT on the 1st of the next month). Reconciliation compares against this value |
| `closing_available_balance` | `NUMERIC(28,8)` | `>= 0`, `<= closing_ledger_balance` | Available balance at the cutoff |
| `snapshot_at` | `TIMESTAMP` | default now | When the snapshot was generated. This is not the cutoff itself |

## 4. Indexes

| Index | Used for |
|---|---|
| `transactions(sender_account_id)`, `transactions(receiver_account_id)` | Account history |
| `transactions(status)` | Verification and reconciliation, which filter on `COMPLETED` |
| `held_balance(sender_account_id, sender_currency_code) WHERE status = 'HELD'` | Summing active holds |
| `monthly_balance_snapshots(snapshot_year, snapshot_month)` | Looking up snapshots for a period |
| `UNIQUE(idempotency_key)`, `UNIQUE(original_event_id)` | Idempotency and reversal lookups, and their guarantees |

## 5. SQL Checks

### 5.1 Balances and history of one account

```sql
SELECT currency_code, opening_balance, ledger_balance, available_balance,
       ledger_balance - available_balance AS held_balance
FROM account_balances
WHERE account_id = 2
ORDER BY currency_code;

SELECT event_id, transaction_type, original_event_id, sender_account_id, receiver_account_id,
       source_amount, source_currency_code, exchange_rate,
       destination_amount, destination_currency_code, status, created_at
FROM transactions
WHERE sender_account_id = 2 OR receiver_account_id = 2
ORDER BY created_at DESC;
```

### 5.2 Total money per currency

Same-currency transfers move money between accounts without changing the total. Only cross-currency
transfers change the total of a currency, so each currency's total ledger balance should equal its total
opening balance plus its net FX flow:

```sql
WITH balances AS (
    SELECT currency_code,
           SUM(opening_balance) AS total_opening,
           SUM(ledger_balance)  AS total_ledger
    FROM account_balances
    GROUP BY currency_code
),
fx AS (
    SELECT currency_code, SUM(amount) AS net_fx
    FROM (
        SELECT destination_currency_code AS currency_code, destination_amount AS amount
        FROM transactions
        WHERE status = 'COMPLETED' AND source_currency_code <> destination_currency_code
        UNION ALL
        SELECT source_currency_code, -source_amount
        FROM transactions
        WHERE status = 'COMPLETED' AND source_currency_code <> destination_currency_code
    ) movements
    GROUP BY currency_code
)
SELECT b.currency_code,
       b.total_opening,
       COALESCE(f.net_fx, 0)                                      AS net_fx,
       b.total_opening + COALESCE(f.net_fx, 0)                    AS expected_total,
       b.total_ledger,
       b.total_ledger - (b.total_opening + COALESCE(f.net_fx, 0)) AS discrepancy
FROM balances b
LEFT JOIN fx f ON f.currency_code = b.currency_code
ORDER BY b.currency_code;
```

### 5.3 Inject and revert a discrepancy

This is used by API test T19 to show that `GET /ledger/verification` detects a balance changed outside the
transfer path:

```sql
-- Inject: add 1 EUR to account 1 without a transaction
UPDATE account_balances
SET ledger_balance = ledger_balance + 1, available_balance = available_balance + 1
WHERE account_id = 1 AND currency_code = 'EUR';

-- Revert
UPDATE account_balances
SET ledger_balance = ledger_balance - 1, available_balance = available_balance - 1
WHERE account_id = 1 AND currency_code = 'EUR';
```

### 5.4 Holds and snapshots

```sql
-- Active holds. This should be empty, because funds are reserved and captured in the same database transaction
SELECT * FROM held_balance WHERE status = 'HELD';

-- Snapshots for one month
SELECT * FROM monthly_balance_snapshots
WHERE snapshot_year = 2026 AND snapshot_month = 11
ORDER BY account_id, currency_code;
```
