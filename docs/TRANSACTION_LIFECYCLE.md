# Transaction Lifecycle and Method Execution Flow

This document explains the transfer and reversal execution paths in the Java backend, including method responsibilities, database transaction boundaries, and balance movements.

Back to the [README](../README.md).

## Assignment Requirements Covered by This Lifecycle

Each row maps an assignment requirement to the part of the lifecycle that meets it and the section that explains it.

| Assignment requirement | How the lifecycle meets it | Section |
|---|---|---|
| Record a transaction: `POST /transactions` with source account, destination account and amount | The request carries the sender, receiver, source amount and both currencies. It is validated first, then `executeTransfer()` writes it | 1 |
| The transaction is atomic: both accounts are updated, or neither is | The transaction row, hold, sender debit, receiver credit and any new receiver balance belong to one database transaction. A confirmed rollback discards all writes made by that attempt | 2, 2.4, 4.3 |
| Return the transaction ID and a confirmation | HTTP 201 contains `eventId` and `status: COMPLETED`. In the current API flow, a new transfer's response is mapped after the transactional proxy has committed successfully. A replay returns the existing result | 1, 3, 5 |
| The source balance decreases and the destination balance increases by the same amount | Capture debits the source amount and credit adds the destination amount. Same-currency transfers use rate 1. Across currencies, the destination amount is source amount × rate, rounded to 8 decimal places | 2.3, 4.1 |
| Reject a transfer when the source balance is too low | Reservation requires sufficient available funds. Otherwise the service throws `INSUFFICIENT_FUNDS` (409), and this attempt's transaction and balance writes roll back | 2.2, 4.2 |
| Transaction history ordered by timestamp | `GET /accounts/{id}/transactions` calls a repository query ordered by `createdAt DESC` (`created_at`), newest first. The query includes transactions sent or received by the account | 3, 4.2 |
| Reversal posted as a correction transaction | A reversal is a new `REVERSAL` transaction that runs through the same `executeTransfer()` steps. The original stays `COMPLETED`, and each transfer can be reversed only once | 6 |
| A repeated request causes no extra transfer | The required `Idempotency-Key` identifies the request. The same key and equivalent payload return the stored result; a different payload is rejected. A unique constraint also protects concurrent submissions | 4.4, 5 |
| Transfers between accounts in different currencies | The rate is fetched before the database transaction and stored with the converted amount. Step 2 opens the receiver's balance in a new currency. A reversal reuses the stored amounts instead of fetching a new rate | 1, 2.1, 6 |
| Simultaneous transfers to the same account | Balance rows are locked in a fixed order, and balances change only through conditional SQL arithmetic, so no update is lost. `CHECK` constraints block negative balances | 2.1, 5 |
| Ledger verification and month-end reconciliation | Successful transfers in this flow commit a `COMPLETED` transaction and a `CAPTURED` hold. Verification recomputes balances from opening balances, completed movements and active holds. Monthly reconciliation uses completed movements and current balances or snapshots. See the [README](../README.md#verification-and-reconciliation) | 3, 5 |

## 1. Transfer Request and Preparation

`POST /transactions` accepts a transfer request and a UUID `Idempotency-Key` header.

| Class / Method | Responsibility |
|---|---|
| `TransactionController.transfer()` | Declares the UUID header and `@Valid` request body. Spring validates them before invoking the method; the method delegates to the service and returns HTTP 201 on success. |
| `TransactionService.transfer()` | Coordinates validation, idempotency, FX conversion and execution. |
| `validateTransferRequest()` | Checks account IDs, prohibits self-transfers, and validates positive amounts and supported precision. |
| `TransactionRepository.findByIdempotencyKey()` | Looks up a previously submitted request. |
| `validateIdempotencyPayload()` | Checks transaction type, sender, receiver, source amount and both currencies against an existing transaction. |
| `validateAccounts()` | Calls `AccountRepository.existsById()` for both accounts. |
| `ExchangeRateService.getExchangeRate()` | Validates currency codes and returns the applied rate. |
| `ExchangeRateService.validateCurrency()` | Validates each currency using `Currency.getInstance()`. |
| `ExchangeRateClient.getExchangeRate()` | Fetches the external rate for cross-currency transfers. Same-currency transfers skip this call. |
| `calculateDestinationAmount()` | Multiplies the source amount by the rate, rounds to 8 decimal places using `HALF_EVEN`, and validates the result. |
| `createTransaction()` | Creates a new UUID event ID and a `TRANSFER` object with status `PENDING`, retry count 0 and no error code. |
| `TransactionExecutionService.executeTransfer()` | Executes the financial writes within a single database transaction. |
| `TransactionMapper.toTransactionResponse()` | Converts the returned transaction to the response DTO. |

The exchange rate is fetched before the financial transaction begins (Section 2). Same-currency transfers use a rate of exactly 1. Cross-currency rates are validated and rounded to 12 decimal places using `HALF_EVEN`. A successful idempotent replay returns before the account and FX preparation steps.

```mermaid
flowchart TD
    A["POST /transactions"] --> B["Spring request validation"]
    B --> C["Controller calls TransactionService.transfer()"]
    C --> D["Validate request and require key"]
    D --> E["findByIdempotencyKey()"]
    E --> F{"Existing transaction?"}
    F -->|Yes| G["validateIdempotencyPayload()"]
    G --> H["toTransactionResponse()"]
    F -->|No| I["validateAccounts()"]
    I --> J["getExchangeRate()"]
    J --> K["calculateDestinationAmount()"]
    K --> L["createTransaction(): PENDING"]
    L --> M["executeTransfer() and successful commit"]
    M --> H
    H --> N["HTTP 201"]
```

The diagram shows successful and replay paths. Validation failures exit through exceptions. Concurrent duplicate recovery is described in Section 5.

## 2. Atomic Transaction Execution

`TransactionExecutionService.executeTransfer()` groups the financial writes into **one database transaction**. In the current API path, Spring's transactional proxy opens the transaction, invokes the method, and commits before returning a successful result to the calling service. The final `saveAndFlush()` is still inside the uncommitted transaction.

The current execution path propagates business and database failures as unchecked exceptions, which trigger rollback. A confirmed rollback discards this attempt's transaction, hold, balance updates and newly created receiver balance together. A lost commit acknowledgement is a separate case: the client may not know whether the whole transaction committed (Section 4.4).

**Key terms.** Each account has one `account_balances` row for each currency it holds. Besides a fixed `opening_balance`, the row has two amounts that transfers change:

- The **ledger balance** records the account's posted balance in that currency.

- The **available balance** is the part it can spend right now. It is lower than the ledger balance while money is reserved, and the database enforces `ledger_balance >= available_balance`.

A **hold** is a `held_balance` row, keyed by the transaction's event ID, that records how much was reserved from the sender. A transfer moves money in three stages:

- **Reserve (step 4):** the sender's available balance goes down, and the hold is saved as `HELD`.

- **Capture (step 5):** the sender's ledger balance goes down by the same amount.

- **Credit (step 6):** the receiver's balances go up, and the hold is marked `CAPTURED`.

All three stages run in the same database transaction. Other sessions using the configured PostgreSQL `READ COMMITTED` isolation do not read these uncommitted intermediate changes. Queries started at different times may see different committed snapshots.

```mermaid
flowchart TD
    Start(["Transactional proxy starts the transaction"])
    subgraph TX ["One database transaction"]
        S1["Step 1 - Check the status is PENDING, then save it as PROCESSING"] --> S2["Step 2 - Create the receiver's currency balance if missing"]
        S2 --> S3["Step 3 - Lock both balance rows in a fixed order"]
        S3 --> S4["Step 4 - Reserve: lower the sender's available balance, save hold as HELD"]
        S4 --> S5["Step 5 - Capture: lower the sender's ledger balance"]
        S5 --> S6["Step 6 - Credit: raise the receiver's balances, mark hold CAPTURED"]
        S6 --> S7["Step 7 - Mark COMPLETED and flush"]
    end
    Start --> S1
    S7 --> Commit["Spring proxy attempts commit"]
    Commit -->|Success| Done(["Return committed result to the service"])
    TX -.->|"Unchecked execution failure"| Rollback(["Rollback this attempt's writes"])
    Commit -->|"Confirmed abort"| Rollback
    Commit -->|"Outcome cannot be confirmed"| Unknown(["Resolve using the same key and payload"])
```

Section 4.1 shows the balance values for steps 4 to 7; its Step column maps each row to a step here. Sections 4.2 to 4.4 show what happens when a step fails. Steps 1 to 3 change no amount, and step 2 at most adds a zero balance for the receiver.

### 2.1 What Each Step Does and Why

| # | Step | What happens | Why it is needed | Method |
|---:|---|---|---|---|
| 1 | Save the record | The status must be `PENDING`, otherwise `INVALID_TRANSACTION_STATUS` is thrown. The status changes to `PROCESSING`, then the transaction row is inserted and flushed | The hold saved in step 4 references this row (`held_balance.event_id` is a foreign key to `transactions.event_id`), so the row must exist first. A duplicate `Idempotency-Key`, or a second reversal of the same transfer, fails here on its unique constraint before any balance is touched. If the conflicting row is not committed yet, the insert waits for it first. The caller then handles the exception (Sections 5 and 6) | `executeTransfer()`, `TransactionRepository.saveAndFlush()` |
| 2 | Create the receiver's balance if missing | Insert a zero balance with `INSERT ... ON CONFLICT DO NOTHING`. This runs before explicit ordered balance-row locking and sender reservation. It still acquires database locks and may wait on conflicting uncommitted operations, including a competing insert of the same key | Allows the receiver to hold a new currency. The receiver's main account must already exist | `createAccountBalanceIFNotExist()` |
| 3 | Lock the balances | Lock sender and receiver balance rows with `FOR NO KEY UPDATE`, sorted in Java by account ID and then currency code | Consistent ordering mitigates the bidirectional balance-row deadlock. If a required row is absent, throw `CURRENCY_BALANCE_NOT_FOUND` (404); normally this is the sender's currency balance, because step 2 ensures the destination balance | `lockBalancesInOrder()`, `lockBalanceRow()` |
| 4 | Reserve | The sender's available balance is lowered, but only if it is large enough. A hold record is saved as `HELD` | This is the insufficient-funds check: `INSUFFICIENT_FUNDS` is thrown when the update changes no row | `reserveFunds()` |
| 5 | Capture | Read and validate the hold, then lower the sender's ledger balance by the source amount | Debits the amount reserved for this transfer. Ledger and available balances match afterwards only if no other active reservations remain. Failure codes are detailed in Section 2.3 | `completeTransfer()`, `captureBalance()` |
| 6 | Credit | The receiver's ledger and available balances are raised, and the hold is marked `CAPTURED` | The money arrives. The hold record is kept as history. This step fails with `TRANSACTION_FAILED` if no row changes | `completeTransfer()`, `creditBalance()` |
| 7 | Finish | Mark the transaction `COMPLETED`, clear its error code and flush. After the method body returns, the proxy attempts commit | The writes become committed together. The calling service receives a normal return only after successful commit in this API path | `executeTransfer()`, transactional proxy |

### 2.2 Step 4 in Detail: `reserveFunds()`

1. Call `AccountBalanceRepository.reserveBalance()` to subtract the source amount from the sender's available balance, conditional on sufficient available funds and a positive amount.

2. Require exactly one updated row; otherwise throw `INSUFFICIENT_FUNDS`.

3. Create a `HeldBalance` with the event ID, sender account ID, source currency, source amount and status `HELD`.

4. Call `HeldBalanceRepository.saveAndFlush()`.

### 2.3 Steps 5 and 6 in Detail: `completeTransfer()`

Items 1 to 4 make up step 5 (capture), and items 5 to 7 make up step 6 (credit).

1. Call `HeldBalanceRepository.findById(eventId)`; throw `HELD_BALANCE_NOT_FOUND` if absent.

2. Require status `HELD`, and verify that sender account, currency and amount match the transaction. Otherwise throw `INVALID_HELD_BALANCE_STATUS`.

3. Call `AccountBalanceRepository.captureBalance()` to subtract the source amount from the sender's ledger balance. The update requires a positive amount and `ledgerBalance - availableBalance >= amount`.

4. Require exactly one captured row; otherwise throw `TRANSACTION_FAILED`.

5. Call `AccountBalanceRepository.creditBalance()` to add the destination amount to the receiver's ledger and available balances. Its `WHERE` clause matches the receiver account ID and destination currency and requires a positive amount. Crediting does not require a sufficient-funds check.

6. Require exactly one credited row; otherwise throw `TRANSACTION_FAILED`.

7. Set the hold status to `CAPTURED` and call `HeldBalanceRepository.saveAndFlush()`.

### 2.4 How the Transaction Boundary Works

- `executeTransfer()` is public, annotated with `jakarta.transaction.Transactional`, and belongs to a separate Spring bean. The current `TransactionService.transfer()` and `TransactionReversalService.reverse()` methods do not open an outer transaction. Their calls pass through the execution bean's proxy, which starts the financial transaction and commits before returning successfully to the caller. If a future caller supplies an outer transaction, the default propagation can join it and defer commit until that outer boundary.

- A same-class call bypasses proxy interception and does not independently establish the annotated transaction boundary. It can still run within an already active transaction. The private `reserveFunds()` and `completeTransfer()` helpers participate in the transaction opened for `executeTransfer()`.

- `saveAndFlush()` flushes pending persistence changes to the database, allowing constraints such as the unique idempotency key to be checked before later operations. **Flush is not commit.** Some failures can still occur at commit time.

- `TransferException` extends `RuntimeException`; translated database exceptions such as `DataIntegrityViolationException` are also unchecked. When these escape the execution method, the transactional interceptor rolls back the transaction. This describes the current failure path; it is not a claim that every possible checked exception automatically triggers rollback.

- FX preparation happens before this financial transaction, so it does not hold the transfer's balance locks during the network call. A reversal makes no FX network call: `createReversalTransaction()` derives its rate from stored amounts.

The proxy and rollback rules are described in Spring's [transaction annotation documentation](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html) and [rollback documentation](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html).

## 3. Transaction and Hold States

```mermaid
stateDiagram-v2
    state "Rollback confirmed" as RolledBack
    state "Commit outcome unknown" as Unknown
    [*] --> PENDING: Java object created
    PENDING --> PROCESSING: First database write
    PROCESSING --> COMPLETED: Financial operations succeed
    COMPLETED --> [*]: Commit succeeds
    PROCESSING --> RolledBack: Unchecked execution failure
    COMPLETED --> RolledBack: Failure before commit or confirmed abort
    COMPLETED --> Unknown: Commit acknowledgement lost
    RolledBack --> [*]
    Unknown --> [*]: Resolve with the same key and payload
```

| Transaction state | Current behaviour |
|---|---|
| `PENDING` | Initial in-memory object; not separately persisted in this flow. |
| `PROCESSING` | First flushed state, within the uncommitted transaction. |
| `COMPLETED` | Final state; durable only after successful commit. |
| `FAILED` / `CANCELLED` | Reserved for future functionality; not persisted by the current failure path. |

```mermaid
stateDiagram-v2
    state "Rollback confirmed" as RolledBack
    state "Commit outcome unknown" as Unknown
    [*] --> HELD: Reserve and save hold
    HELD --> CAPTURED: Capture and credit succeed
    CAPTURED --> [*]: Commit succeeds
    HELD --> RolledBack: Unchecked execution failure
    CAPTURED --> RolledBack: Later failure with confirmed rollback
    CAPTURED --> Unknown: Commit acknowledgement lost
    RolledBack --> [*]
    Unknown --> [*]: Resolve the transaction result
```

The hold status `RELEASED` and `AccountBalanceRepository.releaseBalance()` are available for future release or cancellation handling. The current transfer and reversal execution paths do not call `releaseBalance()`; failed reservations are undone by database rollback.

`RolledBack` and `Unknown` describe outcomes in the diagrams; they are not transaction or hold enum values. A confirmed rollback removes the new database writes but does not reset the mutated Java object's fields.

For transaction history, `AccountService` calls `TransactionRepository.findBySenderAccountIdOrReceiverAccountIdOrderByCreatedAtDesc()`. This selects sent and received transactions and sorts by `createdAt` descending. It does **not** filter by status. Successful requests in the current synchronous execution path commit `COMPLETED` rows; failed attempts that roll back leave no new history row. Data inserted through other paths can have other statuses, and equal creation timestamps have no specified secondary ordering.

## 4. Balance Movement and Failure Cases

### 4.1 Successful Transfer

Assume account A transfers 200 SGD to account B with an exchange rate of 1.

| Step (Section 2) | Stage | A ledger | A available | Hold record | B ledger | B available |
|---|---|---:|---:|---|---:|---:|
| Before step 1 | Initial | 1,000 | 1,000 | None | 500 | 500 |
| 4 | `reserveBalance()` | 1,000 | 800 | Not yet written | 500 | 500 |
| 4 | Save `HELD` | 1,000 | 800 | 200 HELD | 500 | 500 |
| 5 | `captureBalance()` | 800 | 800 | 200 HELD | 500 | 500 |
| 6 | `creditBalance()` | 800 | 800 | 200 HELD | 700 | 700 |
| 6 | Save `CAPTURED` | 800 | 800 | 200 CAPTURED | 700 | 700 |
| After step 7 | Successful proxy commit | 800 | 800 | 200 CAPTURED | 700 | 700 |

The hold retains its amount for history after capture, but its `CAPTURED` status excludes it from active holds. In this example there are no other reservations, so the active held amount is zero after completion. The intermediate hold status and balance difference can temporarily disagree inside the transaction: immediately after capture, the hold is still `HELD` while A's ledger and available balances already match. Other database sessions do not read that uncommitted intermediate state. A confirmed rollback restores the balances to their pre-attempt values and discards the new transaction and hold.

### 4.2 Failure Example: Insufficient Funds

Account A has 100 SGD and tries to transfer 200 SGD to account B, which already holds SGD.

| Step (Section 2) | What happens | A ledger | A available | Hold record | Transaction row | B ledger | B available |
|---|---|---:|---:|---|---|---:|---:|
| Before step 1 | – | 100 | 100 | None | None | 500 | 500 |
| 1 | The transaction is inserted as `PROCESSING` | 100 | 100 | None | `PROCESSING` (uncommitted) | 500 | 500 |
| 2 | B already has an SGD balance, so nothing is inserted | 100 | 100 | None | `PROCESSING` (uncommitted) | 500 | 500 |
| 3 | The A and B balance rows are locked | 100 | 100 | None | `PROCESSING` (uncommitted) | 500 | 500 |
| 4 | `reserveBalance()` matches 0 rows, because `available_balance >= 200` is false. `INSUFFICIENT_FUNDS` is thrown | 100 | 100 | None | `PROCESSING` (uncommitted) | 500 | 500 |
| Rollback | PostgreSQL discards the transaction row and releases both locks | 100 | 100 | None | **None** | 500 | 500 |

The client receives HTTP 409:

```json
{ "errorCode": "INSUFFICIENT_FUNDS", "message": "Insufficient available funds", "timestamp": "..." }
```

- **Balances:** unchanged. Steps 5 to 7 never ran.

- **History:** the attempt does not appear in `GET /accounts/{id}/transactions`, because no transaction row was committed.

- **Idempotency:** this new attempt's key was not committed. Retrying the same key and payload may execute again; success still requires sufficient funds and all other validations to pass. Any previously committed record for a key is retained.

### 4.3 Failure Example: Rollback of an Automatically Created Balance

Both main accounts already exist. Account C holds only SGD and tries to send 10 USD to account D, which has no USD balance yet. This example uses a new idempotency key.

| Step (Section 2) | What happens | C's USD balance | D's USD balance | Transaction row |
|---|---|---|---|---|
| Before step 1 | – | Does not exist | Does not exist | None |
| 1 | The transaction is inserted as `PROCESSING` | Does not exist | Does not exist | `PROCESSING` (uncommitted) |
| 2 | `INSERT ... ON CONFLICT DO NOTHING` creates D's USD balance at 0 | Does not exist | 0 / 0 (uncommitted) | `PROCESSING` (uncommitted) |
| 3 | `lockBalanceRow()` finds no row for C's USD balance, so `lockBalancesInOrder()` throws `CURRENCY_BALANCE_NOT_FOUND` | Does not exist | 0 / 0 (uncommitted) | `PROCESSING` (uncommitted) |
| Rollback | PostgreSQL discards the transaction row **and** D's new USD balance | Does not exist | **Does not exist** | **None** |

The client receives HTTP 404 `CURRENCY_BALANCE_NOT_FOUND`. In this confirmed rollback, D's zero balance created by the attempt is removed with the transaction row. Receiver balances that already existed are preserved.

### 4.4 Validation and Execution Failure Handling

The outcome depends on where the failure happens:

- **Before financial execution:** validation or preparation rejects the request without making this attempt's financial writes. A record from an earlier request may already exist, for example when a key is reused with a different payload.
- **Execution fails and rollback is confirmed:** the transaction row, hold, balance updates and new receiver balance created by this attempt are discarded. Previously committed data remains.
- **Commit or response outcome is uncertain:** a lost connection or timeout can prevent the caller from learning that commit succeeded. Do not infer rollback from a missing successful HTTP response.

The current code does not persist a separate `FAILED` audit row for a rolled-back attempt. This does not mean a failed HTTP request has erased an existing idempotency record.

**Before the database transaction** (controller and `TransactionService.transfer()`)

| Case | Detected by | Error code | HTTP | What the client should do |
|---|---|---|---:|---|
| Malformed JSON | Spring MVC JSON parsing | Framework-managed response; no custom application code is guaranteed | 400 | Fix the request |
| Missing field; invalid account ID; amount `<= 0`, more than 20 integer digits or more than 8 decimal places; currency not three capital letters | Bean Validation (`@Valid` on `TransferRequest`) | Framework-managed response; no custom application code is guaranteed | 400 | Fix the request |
| `Idempotency-Key` header missing or not a UUID | Spring MVC | Framework-managed response; no custom application code is guaranteed | 400 | Send a UUID key |
| Sender and receiver are the same account | `validateTransferRequest()` | `SELF_TRANSFER_NOT_ALLOWED` | 400 | Fix the request |
| Same key reused with a different payload | `validateIdempotencyPayload()` | `DUPLICATE_TRANSACTION` | 409 | Use a new key for a new transfer |
| Sender or receiver account does not exist | `validateAccounts()` | `SENDER_ACCOUNT_NOT_FOUND` / `RECEIVER_ACCOUNT_NOT_FOUND` | 404 | Fix the account ID |
| Currency code is not recognized by Java's `Currency.getInstance()` | `ExchangeRateService.validateCurrency()` | `INVALID_CURRENCY` | 400 | Fix the currency |
| The rate provider does not support the pair (it returns HTTP 422) | `ExchangeRateClient` | `UNSUPPORTED_CURRENCY` | 400 | Use a supported pair |
| The client catches a provider HTTP error other than 422, or another `RestClientException` such as a connection or timeout failure | `ExchangeRateClient.getExchangeRate()` | `EXCHANGE_RATE_UNAVAILABLE` | 503 | Retry later with the same key and payload |
| The provider's response is missing or invalid, or its rate fails validation after rounding | `ExchangeRateService.getExchangeRate()` | `INVALID_EXCHANGE_RATE` | 500 | Investigate the rate response; preserve key and payload when retrying |
| The converted amount rounds to 0 or exceeds the supported precision | `calculateDestinationAmount()` | `INVALID_AMOUNT` | 400 | Send a larger or smaller amount |

**Execution failures and recovery** (a confirmed rollback discards this attempt's writes)

| Case | Step | Error code | HTTP | What the client should do |
|---|---:|---|---:|---|
| Input status is not `PENDING` (defensive check; the current services build `PENDING`) | 1 | `INVALID_TRANSACTION_STATUS` | 409 | Investigate the internal call; the HTTP request does not supply this status |
| A concurrent request with the same key committed first | 1 | Recovery returns its result, or throws `DUPLICATE_TRANSACTION` for a different payload | 201 / 409 | Read the recovered result; use a new key only for a different intended operation |
| The sender has no balance in the source currency | 3 | `CURRENCY_BALANCE_NOT_FOUND` | 404 | Use a currency the sender holds |
| The sender's available balance is too low | 4 | `INSUFFICIENT_FUNDS` | 409 | Fund the source balance before retrying the same operation |
| The hold is missing or does not match the transaction (defensive) | 5 | `HELD_BALANCE_NOT_FOUND` / `INVALID_HELD_BALANCE_STATUS` | 500 / 409 | Report a bug |
| Capture or credit changes no row (defensive) | 5 / 6 | `TRANSACTION_FAILED` | 500 | Report a bug |
| An unrecovered database exception reaches the advice as `DataAccessException`, for example a translated constraint or locking error | Database operation | `DATABASE_ERROR` | 500 | Investigate; preserve the same key and payload when retrying |

`GlobalExceptionHandler` maps `TransferException` to the application's error codes and maps `DataAccessException` to HTTP 500 `DATABASE_ERROR`. Connection and commit failures can surface through other exception types, so this handler does not guarantee the same error body for every infrastructure failure. HTTP status alone does not establish whether commit occurred.

**Uncertain outcome.** Retry with the **same `Idempotency-Key` and the same payload**. For a reversal, preserve the same key and original event ID.

- If the original request committed, a valid replay returns its existing transaction (201) without moving money again.
- If it rolled back and no record exists, a retry can attempt execution again, subject to current validation, rates and available funds.
- If the original request is still running, a retry can encounter the concurrent uniqueness path in Section 5.

Generating a new key for an uncertain retry can create a second transfer if the first one already committed. A conflicting replay does not remove or replace the transaction already stored under the original key.

**Reversals** share the execution checks. For example, `INSUFFICIENT_FUNDS` means the original receiver's available balance in the reversal source currency cannot cover the amount being returned. Before execution, Section 6's original-transaction and duplicate-reversal checks also apply.

## 5. Idempotency and Concurrency

A valid repeated transfer with the same key and equivalent payload rebuilds the response from the stored transaction and returns HTTP 201 without executing again. A different payload using the same key throws `DUPLICATE_TRANSACTION`. Payload validation compares type, sender, receiver, source amount and both currencies; amount comparison uses `BigDecimal.compareTo()`.

Concurrent requests can both pass the initial lookup. The database unique constraint on `idempotency_key` protects against duplicate writes. In this collision path, `TransactionService.transfer()` catches `DataIntegrityViolationException` outside the transactional execution call, after the failed attempt has rolled back, and looks up the key again. An equivalent stored payload returns HTTP 201; a different payload throws `DUPLICATE_TRANSACTION` (409). If the lookup finds no recoverable record, the original exception is rethrown and the `DataAccessException` handler returns HTTP 500 `DATABASE_ERROR`.

```mermaid
sequenceDiagram
    participant A as Request A
    participant DB as PostgreSQL
    participant B as Request B
    Note over A,B: Same Idempotency-Key and same payload
    A->>DB: findByIdempotencyKey()
    DB-->>A: Not found
    B->>DB: findByIdempotencyKey()
    DB-->>B: Not found
    Note over A,B: Both validate accounts and get the exchange rate
    A->>DB: executeTransfer() inserts the transaction row
    B->>DB: executeTransfer() inserts a row with the same key
    Note over DB,B: B waits on the unique index while A is uncommitted
    A->>DB: Steps 2 to 7 (create balance if missing, lock, reserve, capture, credit, COMPLETED)
    A->>DB: COMMIT
    DB-->>A: Committed
    DB-->>B: Unique violation on idempotency_key
    Note over B: B's database transaction rolls back
    B->>B: Catch DataIntegrityViolationException
    B->>DB: findByIdempotencyKey()
    DB-->>B: A's COMPLETED transaction
    B->>B: validateIdempotencyPayload()
    Note over A,B: Both return HTTP 201 with the same eventId
```

At most one transfer can be committed under that unique key. The diagram shows A committing first. If A has already committed when B inserts, the conflicting insert need not wait. If A rolls back, B can proceed with its own insert and attempt execution under its own event ID. B's result still depends on validation, balances and any other concurrent operations; A's failure does not determine B's final result.

**Balance locking.** Updates use conditional SQL arithmetic. `lockBalancesInOrder()` acquires the explicit row locks in a consistent order, mitigating the targeted A-to-B / B-to-A balance-row deadlock. This does not guarantee that every possible database deadlock is eliminated: other writers, constraints and lock dependencies still matter.

**Receiver creation.** Step 2 runs before explicit ordered balance-row locking and sender reservation. `INSERT ... ON CONFLICT DO NOTHING` is not lock-free: it acquires a table lock and can wait on a conflicting uncommitted insert. This does not mean every ordinary balance update necessarily blocks that insert.

**Snapshot interaction.** Step 2 is this path's first write to `account_balances`. If a snapshot transaction already holds `SHARE ROW EXCLUSIVE` on that table, a new transfer waits at this statement. Conversely, the snapshot must wait for existing conflicting balance-writing transactions to finish. PostgreSQL documents these lock conflicts and deadlock behaviour in [Explicit Locking](https://www.postgresql.org/docs/18/explicit-locking.html).

**Deadlock handling.** The current services have no automatic deadlock retry. If PostgreSQL detects a deadlock (`40P01`), it aborts one participating transaction. When the failure reaches the current advice as a translated `DataAccessException`, the response is HTTP 500 `DATABASE_ERROR`. A confirmed aborted attempt leaves no new committed transaction; a client retry should preserve the key and payload. Existing records for that key remain subject to the normal replay checks.

## 6. Reversal Lifecycle

`POST /transactions/{eventId}/reversal` creates a separate financial transaction linked to the original transfer. The original record is retained.

| Method | Responsibility |
|---|---|
| `TransactionController.reverse()` | Accepts the original event ID and idempotency key; returns HTTP 201 on success. |
| `TransactionReversalService.reverse()` | Coordinates validation, duplicate checks and reversal execution. |
| `findByIdempotencyKey()` | Checks whether the reversal request key has already been used. |
| `validateIdempotencyPayload()` | Requires a `REVERSAL` referencing the requested original event ID. |
| `TransactionRepository.findById()` | Loads the original transaction. |
| `validateOriginalTransaction()` | Requires an original `TRANSFER` with status `COMPLETED`. |
| `findByOriginalEventId()` | Checks whether a reversal already exists. |
| `handleExistingReversal()` | Returns the existing reversal for the same key; otherwise throws `TRANSACTION_ALREADY_REVERSED`. |
| `createReversalTransaction()` | Creates a new `PENDING` reversal, swaps account IDs, currencies and amounts, and calculates the reversal rate from the original amounts. |
| `TransactionExecutionService.executeTransfer()` | Runs Section 2 steps 1 to 7 unchanged. For a reversal, step 1 can also fail on the unique `original_event_id` constraint, which leads to the re-check branch in the diagram below. |
| `TransactionMapper.toTransactionResponse()` | Maps the reversal to the response DTO. |

```mermaid
flowchart TD
    A["POST /transactions/{eventId}/reversal"] --> B["findByIdempotencyKey()"]
    B --> C{"Key already used?"}
    C -->|Yes| C2{"REVERSAL of the same original?"}
    C2 -->|Yes| R1["201: existing reversal"]
    C2 -->|No| E1["409 DUPLICATE_TRANSACTION"]
    C -->|No| D["findById(): original transaction"]
    D --> F{"Original found?"}
    F -->|No| E2["404 TRANSACTION_NOT_FOUND"]
    F -->|Yes| G{"Type is TRANSFER?"}
    G -->|No| E3["409 REVERSAL_NOT_ALLOWED"]
    G -->|Yes| H{"Status is COMPLETED?"}
    H -->|No| E4["409 INVALID_TRANSACTION_STATUS"]
    H -->|Yes| I["findByOriginalEventId()"]
    I --> J{"Reversal found?"}
    J -->|Yes| SameKey{"Existing reversal uses this key?"}
    SameKey -->|Yes| R1
    SameKey -->|No| E5["409 TRANSACTION_ALREADY_REVERSED"]
    J -->|No| K["createReversalTransaction(): PENDING"]
    K --> L["executeTransfer() through proxy"]
    L -->|"Successful commit"| R2["201: new REVERSAL, COMPLETED"]
    L -->|"Insufficient available funds"| E6["409 INSUFFICIENT_FUNDS"]
    L -->|"DataIntegrityViolationException"| M["Re-check key, then original event ID"]
    M -->|"Key found"| C2
    M -->|"Key absent; reversal found"| SameKey
    M -->|"Neither found"| E7["Rethrow: 500 DATABASE_ERROR"]
```

Checks run from top to bottom, and the first failing check decides the response. Before the controller method runs, Spring MVC rejects a missing or non-UUID `Idempotency-Key` header, or a non-UUID event ID, with HTTP 400. The current custom advice does not define a dedicated handler for these framework validation errors, so its application-specific `errorCode` format is not guaranteed.

Two branches are rare:

- `INVALID_TRANSACTION_STATUS` is defensive in the current API flow, whose successful executions commit `COMPLETED` transactions. Directly inserted data or another execution path could expose other statuses.

- An existing reversal with the same key can be found by `findByOriginalEventId()` if another request commits after the first key lookup. `reverse()` does not wrap its lookups in one transaction, allowing later reads to observe that newly committed record under the current isolation settings.

The diagram shows the main business branches and uniqueness recovery. Section 4.4 also applies to execution and infrastructure failures; rare internal errors include `INVALID_EXCHANGE_RATE` if the derived reversal rate fails validation.

The reversal rate is calculated as reversal destination amount divided by reversal source amount, rounded to 12 places using `HALF_EVEN`. The original amounts are restored directly, not recalculated using a new market rate. The original transaction remains `COMPLETED`.

If concurrent execution raises `DataIntegrityViolationException`, the service first looks up the key again. The stored result must be a `REVERSAL` of the same original event to be returned (201); otherwise it throws `DUPLICATE_TRANSACTION` (409). If the key lookup is empty, it searches by original event ID and calls `handleExistingReversal()`: the same key returns the existing reversal (201), while a different key throws `TRANSACTION_ALREADY_REVERSED` (409). If neither lookup yields a result, the original exception is rethrown and the `DataAccessException` handler returns 500 `DATABASE_ERROR`. Database uniqueness on `original_event_id` prevents two committed reversals from referencing the same transfer.

## 7. Source Code References

This document was checked against source commit [f2226616](https://github.com/jinningxian/financial-ledger-system/commit/f22266164842b59f7bf47ddd8c362f994bd6296f). Relative links below assume this file is saved as `docs/TRANSACTION_LIFECYCLE.md`.

- [TransactionController](../backend/src/main/java/com/jinningxian/ledger/controller/TransactionController.java)

- [TransactionService](../backend/src/main/java/com/jinningxian/ledger/service/TransactionService.java)

- [TransactionExecutionService](../backend/src/main/java/com/jinningxian/ledger/service/TransactionExecutionService.java)

- [TransactionReversalService](../backend/src/main/java/com/jinningxian/ledger/service/TransactionReversalService.java)

- [ExchangeRateService](../backend/src/main/java/com/jinningxian/ledger/service/ExchangeRateService.java)

- [ExchangeRateClient](../backend/src/main/java/com/jinningxian/ledger/client/ExchangeRateClient.java)

- [AccountService](../backend/src/main/java/com/jinningxian/ledger/service/AccountService.java)

- [AccountBalanceRepository](../backend/src/main/java/com/jinningxian/ledger/repository/AccountBalanceRepository.java)

- [TransactionRepository](../backend/src/main/java/com/jinningxian/ledger/repository/TransactionRepository.java)

- [TransferRequest](../backend/src/main/java/com/jinningxian/ledger/dto/TransferRequest.java)

- [TransferException](../backend/src/main/java/com/jinningxian/ledger/exception/TransferException.java)

- [GlobalExceptionHandler](../backend/src/main/java/com/jinningxian/ledger/exception/GlobalExceptionHandler.java)

- [Database schema](../database/schema.sql)

- [API testing guide](API_TESTING.md)

The diagrams describe the current synchronous implementation. `PENDING` and `PROCESSING` are intermediate execution states; the code does not implement a background payment queue or automatic deadlock retry.
