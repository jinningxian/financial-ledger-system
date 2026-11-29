# Financial Ledger System

A ledger service that records transfers between accounts and keeps balances accurate. It is built with
Java 21, Spring Boot 4.2 and PostgreSQL, and includes a small React dashboard for demonstration.

| Document | Contents |
|---|---|
| **README.md** (this file) | What is done and how requirements are met |
| [Frontend](docs/FRONTEND.md) | Dashboard features, error handling, transfer recovery and monetary precision |
| [API_TESTING](docs/API_TESTING.md) | API endpoints, test requests, expected results and test outcomes |
| [DATABASE](docs/DATABASE.md) | SQL scripts, schema design (every column) and SQL queries for checking data |
| [Transaction Lifecycle](docs/TRANSACTION_LIFECYCLE.md) | Function calls, transaction boundaries, balance movements, rollback, idempotency and reversal handling |

## 1. What Is Done

### Functional requirements: all done

| Requirement | Status | How it is implemented |
|---|---|---|
| Record a transaction (`POST /transactions`) | ✅ | Returns `201` with the transaction ID (`eventId`) and `status: COMPLETED` |
| Atomic: both accounts are updated, or neither is | ✅ | The sender debit, the receiver credit, the transaction record and the hold record are written in **one database transaction**. Any error rolls back all of them |
| Query balance (`GET /accounts/{id}`) | ✅ | Returns the ledger, available and held balance for each currency |
| Transaction history (`GET /accounts/{id}/transactions`) | ✅ | Transactions the account sent or received, ordered by timestamp (newest first) |
| Transfer money and reject insufficient balance | ✅ | A conditional SQL update deducts money only if `available_balance >= amount`. Otherwise the request fails with `409 INSUFFICIENT_FUNDS` |

### System behaviours

| Behaviour | Status | How it is implemented |
|---|---|---|
| Reversal / correction | ✅ | `POST /transactions/{eventId}/reversal` creates a new `REVERSAL` transaction that sends the original amounts back in the opposite direction. The original is never changed. A `UNIQUE` constraint allows only one reversal per transfer |
| No duplicate transfers on repeated requests | ✅ | The `Idempotency-Key` header is required. The same key with the same request returns the original transaction. The same key with a different request returns `409`. A `UNIQUE` constraint handles duplicates that arrive at the same moment |
| Verify total money and report discrepancies | ✅ | `GET /ledger/verification` recomputes every balance from its opening balance, completed transactions and active holds, then reports any difference |
| Different currencies with exchange rates | ✅ | Each account has one balance per currency. Rates come from the Frankfurter API, and the applied rate and converted amount are stored on the transaction |
| Simultaneous transfers to the same account | ✅ | Balance rows are locked in a fixed order, balance arithmetic is done inside SQL, and `CHECK` constraints block negative balances |
| Month-end reconciliation | ✅ | Closing balances are saved as monthly snapshots (by a daily job at 00:05 SGT, or through the API). They are compared with balances replayed from the transaction history |

**Extras:** a receiver's balance in a new currency is opened automatically; ledger and available
balances are kept separately, with holds; amounts use exact decimal arithmetic (`NUMERIC(28,8)` and
`BigDecimal`); and there is a React dashboard.

## 2. How It Works

### Transfer flow

1. Validate the request and check the idempotency key.
2. Get the exchange rate. This happens before the database transaction, so no lock is held during the network call.
3. In **one** database transaction:
   1. Insert the transaction record.
   2. Open the receiver's currency balance if it is missing.
   3. Lock both balance rows in a fixed order (account ID, then currency).
   4. Reserve the sender's funds. If there is not enough, the transfer is rejected.
   5. Deduct from the sender and credit the receiver.
   6. Mark the transaction `COMPLETED` and commit.
4. If anything fails, the whole transaction rolls back.

Reversals use the same flow, so they get the same atomicity and concurrency guarantees.

### Concurrency

- **Fixed lock order:** two transfers in opposite directions (A→B and B→A) do not wait on each other in a cycle.
- **Arithmetic in SQL:** updates are `SET balance = balance - :amount`. Balances are never read into Java, changed and written back, so no update is lost.
- **Conditional reservation:** the `WHERE available_balance >= :amount` condition prevents overdrafts.
- **Database constraints** (`CHECK`, `UNIQUE`) are the last line of defence, even if the application has a bug.

### Multi-currency

- For the same currency, the rate is `1` and no external call is made.
- For different currencies, a reference rate comes from Frankfurter. `destination = source × rate`, rounded to 8 decimal places.
- A reversal returns the original amounts and does not fetch a new rate, so it causes no FX gain or loss.

### Verification and reconciliation

```text
Ledger verification:    Expected = Opening Balance + Completed Incoming − Completed Outgoing
Monthly reconciliation: Expected Closing = Monthly Opening + Monthly Incoming − Monthly Outgoing
Snapshot (rebuilt):     Closing = Current Balance − Incoming after cutoff + Outgoing after cutoff
```

- The accounting time zone is `Asia/Singapore`.
- Snapshots can be created any time after the month has ended. They are idempotent and never overwritten.
- The result status is `MONTH_TO_DATE` for the current month, `MONTH_END_RECONSTRUCTED` for a past month with a snapshot, and `HISTORICAL_ESTIMATE` for a past month with no snapshot.

## 3. Getting Started

**Prerequisites:** Java 21, PostgreSQL (tested on 18.7), Node.js 22, and internet access for cross-currency transfers.

1. **Database.** Run the SQL scripts as described in [docs/DATABASE.md](docs/DATABASE.md#1-sql-scripts).
2. **Backend** (http://localhost:8080):

   ```powershell
   cd backend
   $env:DB_USERNAME = "postgres"
   $securePassword = Read-Host "Enter PostgreSQL password" -AsSecureString
   $env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", $securePassword).Password
   $env:JAVA_TOOL_OPTIONS = "-Duser.timezone=Asia/Singapore"
   .\mvnw.cmd spring-boot:run
   ```

3. **Frontend** (http://localhost:5173):

   ```powershell
   cd frontend
   npm ci
   npm run dev
   ```

## 4. Testing

- **Automated:** 24 backend tests (unit tests and PostgreSQL integration tests), all passing. Run them with `.\mvnw.cmd clean test`.
- **Manual API testing:** each requirement was tested through the API. The requests and results are in [docs/API_TESTING.md](docs/API_TESTING.md).
- **Code quality:**
  - `.\mvnw.cmd spotless:check` passes for all 55 Java files.
  - `npm run lint` and `npm run build` pass.

## 5. Assumptions

- Accounts and their opening balances are created in advance, through the seed data.
- The sender must already have a balance in the source currency. The receiver's balance in a new currency is created automatically.
- Self-transfers, overdrafts, fees and interest are not supported.
- Amounts are positive, with at most 8 decimal places.
- Exchange rates are reference rates, not executable market quotes.
- A reversal is a full reversal at the original amounts.
- Completed transactions are never modified. Corrections are always new transactions.
- Completed transaction timestamps are used as accounting posting times, rather than exact database commit times.
- Balance changes are made through controlled application operations.
- No active holds persist across accounting periods.
- All timestamps use Singapore time.

## 6. Limitations and Future Improvements

| Limitation | How I would address it |
|---|---|
| A failed transfer is rolled back and leaves no record | Save a `FAILED` row with its error code in a separate transaction, for auditing |
| One row holds both sides of a transfer (not full double-entry), so FX transfers do not keep per-currency totals equal | Add journal entries (debit and credit lines) and an FX house account for each currency |
| No automatic retry when a deadlock happens | Retry on PostgreSQL deadlock errors with backoff. This is safe because requests are idempotent |
| Concurrency was tested manually only | Add an automated multi-threaded test using Testcontainers |
| Snapshots are rebuilt from current balances, not captured at the exact cutoff | Add an immutable posting time and a balance history table |
| One exchange-rate provider with no cache | Add a rate cache, a fallback provider, and quotes that expire |
| No authentication; the history endpoint is not paginated | Add OAuth2/JWT, and paginate the history |
| Snapshot generation temporarily blocks balance writes | Use incremental aggregation or an append-only journal |
| Scheduler only processes the previous calendar month | Add automatic backfilling for missed accounting periods |

## 7. AI Assistance

AI tools were used to assist with development, debugging, code review, and documentation. All implementations were reviewed and validated through automated tests and manual testing.
