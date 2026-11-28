# API Testing

This document lists every endpoint and gives the test requests for each requirement, with the expected results.
Back to the [README](../README.md).

## 1. Setup

- **Base URL:** `http://localhost:8080` (the dashboard reaches the same API through `http://localhost:5173/api`).
- **Data:** start from a freshly seeded database ([DATABASE.md](DATABASE.md#1-sql-scripts)) and run the tests **in order**. Later tests depend on earlier ones.
- **Tools:** the request blocks below use the IntelliJ HTTP Client format. Paste them into a `.http` file, or send the same requests with Postman or curl.

Seed accounts:

| Account | Opening balances |
|---|---|
| 1 | EUR 2,000 · GBP 1,000 |
| 2 | SGD 5,000 · USD 3,000 · JPY 500,000 |
| 3 | SGD 100 · USD 10,000 |
| 4 | SGD 2,000 |
| 5 | *no balances* |
| 6 | SGD 1,000.12345678 · USD 500.87654321 |
| 7 | USD 3,500 · EUR 1,750 |

The seed also posts one completed transfer: 100 SGD from account 2 to account 3. After seeding, account 2
holds SGD 4,900 and account 3 holds SGD 200.

## 2. Endpoints

| Method | Endpoint | Header | Description |
|---|---|---|---|
| POST | `/transactions` | `Idempotency-Key` (UUID) | Create a transfer |
| POST | `/transactions/{eventId}/reversal` | `Idempotency-Key` (UUID) | Reverse a completed transfer |
| GET | `/accounts/{id}` | – | Account balance for each currency |
| GET | `/accounts/{id}/transactions` | – | Transaction history, newest first |
| GET | `/ledger/verification` | – | Recompute all balances and report discrepancies |
| GET | `/ledger/reconciliation?year=&month=` | – | Monthly reconciliation |
| POST | `/ledger/snapshots?year=&month=` | – | Create month-end snapshots |
| GET | `/ledger/snapshots?year=&month=` | – | Read month-end snapshots |

Transfer request body:

```json
{
  "senderAccountId": 2,
  "receiverAccountId": 3,
  "sourceAmount": 100,
  "sourceCurrencyCode": "SGD",
  "destinationCurrencyCode": "SGD"
}
```

Errors return `{ "errorCode": "...", "message": "...", "timestamp": "..." }`:

| HTTP | Error codes |
|---|---|
| 400 | `INVALID_REQUEST`, `INVALID_AMOUNT`, `INVALID_AMOUNT_PRECISION`, `INVALID_CURRENCY`, `UNSUPPORTED_CURRENCY`, `SELF_TRANSFER_NOT_ALLOWED` |
| 404 | `ACCOUNT_NOT_FOUND`, `SENDER_ACCOUNT_NOT_FOUND`, `RECEIVER_ACCOUNT_NOT_FOUND`, `TRANSACTION_NOT_FOUND`, `CURRENCY_BALANCE_NOT_FOUND` |
| 409 | `INSUFFICIENT_FUNDS`, `DUPLICATE_TRANSACTION`, `TRANSACTION_ALREADY_REVERSED`, `REVERSAL_NOT_ALLOWED`, `INVALID_TRANSACTION_STATUS` |
| 500 | `DATABASE_ERROR`, `TRANSACTION_FAILED`, `INVALID_EXCHANGE_RATE` |
| 503 | `EXCHANGE_RATE_UNAVAILABLE` |

## 3. Test Requests

The text after `→` on each `###` line is the expected result.

### 3.1 Balance, transfer and atomicity

```http
### T1 Query balance → 200, SGD ledgerBalance 4900, availableBalance 4900, heldBalance 0
GET http://localhost:8080/accounts/2

### T2 Transfer 100 SGD from 2 to 3 → 201, status COMPLETED, exchangeRate 1 (note the eventId)
POST http://localhost:8080/transactions
Content-Type: application/json
Idempotency-Key: 00000000-0000-4000-8000-000000000001

{"senderAccountId":2,"receiverAccountId":3,"sourceAmount":100,"sourceCurrencyCode":"SGD","destinationCurrencyCode":"SGD"}

### T3 Insufficient funds → 409 INSUFFICIENT_FUNDS, no balance changes
POST http://localhost:8080/transactions
Content-Type: application/json
Idempotency-Key: 00000000-0000-4000-8000-000000000002

{"senderAccountId":3,"receiverAccountId":4,"sourceAmount":1000000,"sourceCurrencyCode":"SGD","destinationCurrencyCode":"SGD"}

### T4 Self-transfer → 400 SELF_TRANSFER_NOT_ALLOWED
POST http://localhost:8080/transactions
Content-Type: application/json
Idempotency-Key: 00000000-0000-4000-8000-000000000003

{"senderAccountId":2,"receiverAccountId":2,"sourceAmount":10,"sourceCurrencyCode":"SGD","destinationCurrencyCode":"SGD"}

### T5 Sender has no USD balance → 404 CURRENCY_BALANCE_NOT_FOUND (rolled back, nothing saved)
POST http://localhost:8080/transactions
Content-Type: application/json
Idempotency-Key: 00000000-0000-4000-8000-000000000004

{"senderAccountId":4,"receiverAccountId":3,"sourceAmount":10,"sourceCurrencyCode":"USD","destinationCurrencyCode":"USD"}

### T6 Unknown account → 404 ACCOUNT_NOT_FOUND
GET http://localhost:8080/accounts/999

### T7 History → 200, T2 first, then the seed transfer (newest first)
GET http://localhost:8080/accounts/2/transactions
```

### 3.2 Idempotency

```http
### T8 Repeat T2 with the same key and body → 201, same eventId as T2, account 2 is NOT debited again
POST http://localhost:8080/transactions
Content-Type: application/json
Idempotency-Key: 00000000-0000-4000-8000-000000000001

{"senderAccountId":2,"receiverAccountId":3,"sourceAmount":100,"sourceCurrencyCode":"SGD","destinationCurrencyCode":"SGD"}

### T9 Same key with a different amount → 409 DUPLICATE_TRANSACTION
POST http://localhost:8080/transactions
Content-Type: application/json
Idempotency-Key: 00000000-0000-4000-8000-000000000001

{"senderAccountId":2,"receiverAccountId":3,"sourceAmount":200,"sourceCurrencyCode":"SGD","destinationCurrencyCode":"SGD"}
```

### 3.3 Multi-currency

```http
### T10 50 USD from 2 to 1, received as EUR → 201, exchangeRate from Frankfurter, destinationAmount = 50 × rate (8 decimals)
POST http://localhost:8080/transactions
Content-Type: application/json
Idempotency-Key: 00000000-0000-4000-8000-000000000005

{"senderAccountId":2,"receiverAccountId":1,"sourceAmount":50,"sourceCurrencyCode":"USD","destinationCurrencyCode":"EUR"}

### T11 Receiver has no SGD balance yet → 201, account 5 now has an SGD balance (opening 0, ledger 10)
POST http://localhost:8080/transactions
Content-Type: application/json
Idempotency-Key: 00000000-0000-4000-8000-000000000006

{"senderAccountId":2,"receiverAccountId":5,"sourceAmount":10,"sourceCurrencyCode":"SGD","destinationCurrencyCode":"SGD"}

### T12 Check the new balance
GET http://localhost:8080/accounts/5
```

### 3.4 Reversal

Replace `<T2-eventId>`, `<T10-eventId>` and `<T13-eventId>` with the `eventId` values from those responses.

```http
### T13 Reverse T2 → 201, type REVERSAL, originalEventId = T2, from account 3 to account 2, 100 SGD
POST http://localhost:8080/transactions/<T2-eventId>/reversal
Idempotency-Key: 00000000-0000-4000-8000-000000000101

### T14 Repeat T13 with the same key → 201, same reversal returned, no second refund
POST http://localhost:8080/transactions/<T2-eventId>/reversal
Idempotency-Key: 00000000-0000-4000-8000-000000000101

### T15 Reverse T2 again with a new key → 409 TRANSACTION_ALREADY_REVERSED
POST http://localhost:8080/transactions/<T2-eventId>/reversal
Idempotency-Key: 00000000-0000-4000-8000-000000000102

### T16 Reverse a reversal → 409 REVERSAL_NOT_ALLOWED
POST http://localhost:8080/transactions/<T13-eventId>/reversal
Idempotency-Key: 00000000-0000-4000-8000-000000000103

### T17 Reverse the FX transfer T10 → 201, account 1 returns exactly T10's EUR amount, account 2 gets exactly 50 USD back, no new rate fetched
POST http://localhost:8080/transactions/<T10-eventId>/reversal
Idempotency-Key: 00000000-0000-4000-8000-000000000104
```

### 3.5 Ledger verification

```http
### T18 Verify → 200, every row consistent: true, ledgerDiscrepancy 0, availableDiscrepancy 0
GET http://localhost:8080/ledger/verification
```

**T19 Discrepancy detection.** Corrupt one balance with the SQL in [DATABASE.md §5.3](DATABASE.md#53-inject-and-revert-a-discrepancy),
then call T18 again. Expected result: the row for account 1 / EUR shows `ledgerDiscrepancy: 1` and
`consistent: false`. Afterwards, revert the change with the second statement in that section.

### 3.6 Monthly reconciliation and snapshots

Replace `YYYY` and `MM` with the current year and month.

```http
### T20 Current month → 200, reconciliationStatus MONTH_TO_DATE, consistent true
GET http://localhost:8080/ledger/reconciliation?year=YYYY&month=MM

### T21 Future month → 400 INVALID_REQUEST
GET http://localhost:8080/ledger/reconciliation?year=2099&month=1

### T22 Snapshot before the month has ended → 400 INVALID_REQUEST
POST http://localhost:8080/ledger/snapshots?year=YYYY&month=MM

### T23 Snapshot for the previous month → 200; calling it again returns the same snapshots (idempotent)
POST http://localhost:8080/ledger/snapshots?year=PREV_YEAR&month=PREV_MONTH

### T24 Reconcile the previous month → status MONTH_END_RECONSTRUCTED (HISTORICAL_ESTIMATE if no snapshot exists)
GET http://localhost:8080/ledger/reconciliation?year=PREV_YEAR&month=PREV_MONTH

Replace PREV_YEAR and PREV_MONTH with the previous calendar year and month.
```

Past-month results include only balances that existed before that month ended. On a database seeded
during the current month, T23 and T24 therefore return empty lists. The historical logic is also covered
by `MonthlyReconciliationServiceTest`, `MonthlyBalanceSnapshotServiceTest` and
`MonthlyBalanceSnapshotIntegrationTest`.

## 4. Test Results

### 4.1 Functional and behaviour tests

| Scenario | Result |
|---|---|
| Successful transfer | Passed |
| Insufficient funds rejection | Passed |
| Rollback after an injected database failure | Passed |
| Concurrent requests using the same idempotency key | Passed |
| Conflicting idempotency key | Passed |
| Transaction reversal and duplicate reversal prevention | Passed |
| Cross-currency transfer and reversal | Passed |
| Ledger discrepancy detection | Passed |
| Rollback of destination-currency balance creation | Passed |

### 4.2 Concurrency tests

| Scenario | Result |
|---|---|
| Concurrent opposite-direction transfers (A→B and B→A) | 40/40 successful |
| Concurrent transfers into a missing destination-currency balance | 20/20 successful |

The concurrent tests confirmed that every transaction completed, the final balances were as expected, and every transaction event ID was unique.

### 4.3 Automated Tests

- Total tests: 24
- Passed: 24
- Failures: 0
- Errors: 0
- Skipped: 0

The historical balance reconstruction integration test verifies transactions before, exactly at, and after the accounting cutoff using a real PostgreSQL database.