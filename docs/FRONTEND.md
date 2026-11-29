# Frontend Dashboard

The frontend is a simple dashboard built with React, TypeScript and Vite to demonstrate the financial ledger system.

## 1. Features

| Feature | Description |
|---|---|
| Account Overview | Search accounts by ID and display ledger, available and held balances for each currency. |
| Money Transfer | Perform same-currency and cross-currency transfers with input validation. |
| Transaction History | Display transaction details, amounts, exchange rates, statuses and timestamps. |
| Transaction Reversal | Reverse eligible completed transfers. |
| Ledger Verification | Display expected and actual balances and identify discrepancies. |
| Monthly Reconciliation | Review monthly opening balances, incoming and outgoing amounts, closing balances and reconciliation results. |

## 2. Frontend Behaviour

### Error Handling

API errors are displayed on the dashboard. When a new transfer is definitively rejected, such as due to insufficient funds, the user can correct the input and submit a new request.

### Idempotency and Transfer Recovery

- Each new transfer is assigned a unique idempotency key.
- Unresolved requests and their keys are stored in session storage before submission.
- Refreshing the page restores the original transfer details.
- Retrying an unresolved transfer uses the original key.
- Pending requests are cleared after confirmed completion or a definitive rejection of a new request.

### Monetary Precision

Monetary values and exchange rates are parsed using `lossless-json` to avoid JavaScript floating-point precision loss. Financial calculations are handled by the backend.

### Request Protection

Transfer and reversal actions are disabled while a financial request is being processed to prevent accidental simultaneous submissions from the dashboard.

## 3. Design Considerations

- Keep the interface simple and functional.
- Keep financial calculations and business rules in the backend.
- Preserve monetary precision when displaying financial data.
- Support safe retries within the same browser session.

The dashboard is intended for demonstration purposes rather than production use.