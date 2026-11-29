import { useEffect, useState, useRef } from "react";
import type { FormEvent } from "react";

import type {
  AccountResponse,
  TransferRequest,
  TransactionResponse,
} from "./types/ledger";

import {
  getAccount,
  getTransactions,
  createTransfer,
  reverseTransaction,
  ApiError,
} from "./services/ledgerApi";

import "./App.css";
import LedgerVerification from "./components/LedgerVerification";
import MonthlyReconciliation from "./components/MonthlyReconciliation";

// ========================================
// Definitive Transfer Errors
// ========================================

const definitiveTransferErrors = new Set([
  "ACCOUNT_NOT_FOUND",
  "SENDER_ACCOUNT_NOT_FOUND",
  "RECEIVER_ACCOUNT_NOT_FOUND",
  "SELF_TRANSFER_NOT_ALLOWED",
  "INVALID_CURRENCY",
  "UNSUPPORTED_CURRENCY",
  "CURRENCY_BALANCE_NOT_FOUND",
  "INVALID_AMOUNT",
  "INVALID_AMOUNT_PRECISION",
  "INSUFFICIENT_FUNDS",
]);

function isDefinitiveTransferError(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    error.status >= 400 &&
    error.status < 500 &&
    error.errorCode !== null &&
    definitiveTransferErrors.has(error.errorCode)
  );
}

// ========================================
// Pending Transfer Storage
// ========================================

type PendingTransfer = {
  request: TransferRequest;
  key: string;
};

const PENDING_TRANSFER_KEY = "ledger.pendingTransfer";

function loadPendingTransfer(): PendingTransfer | null {
  const stored = sessionStorage.getItem(PENDING_TRANSFER_KEY);

  if (!stored) {
    return null;
  }

  return JSON.parse(stored) as PendingTransfer;
}

function savePendingTransfer(pending: PendingTransfer): void {
  sessionStorage.setItem(
    PENDING_TRANSFER_KEY,
    JSON.stringify(pending),
  );
}

function clearPendingTransfer(): void {
  sessionStorage.removeItem(PENDING_TRANSFER_KEY);
}

// ========================================
// Application
// ========================================

function App() {
  // ========================================
  // Account State
  // ========================================

  const [accountId, setAccountId] = useState("1");
  const [selectedAccountId, setSelectedAccountId] = useState(1);

  const [account, setAccount] =
    useState<AccountResponse | null>(null);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [refreshKey, setRefreshKey] = useState(0);

  // ========================================
  // Transaction History State
  // ========================================

  const [transactions, setTransactions] =
    useState<TransactionResponse[]>([]);

  const [historyLoading, setHistoryLoading] = useState(true);

  const [historyError, setHistoryError] = useState("");

  // ========================================
  // Transfer State
  // ========================================

  const [restoredTransfer] = useState(loadPendingTransfer);

  const [senderAccount, setSenderAccount] = useState(
    () =>
      restoredTransfer
        ? String(restoredTransfer.request.senderAccountId)
        : "",
  );

  const [receiverAccount, setReceiverAccount] = useState(
    () =>
      restoredTransfer
        ? String(restoredTransfer.request.receiverAccountId)
        : "",
  );

  const [amount, setAmount] = useState(
    () => restoredTransfer?.request.sourceAmount ?? "",
  );

  const [sourceCurrency, setSourceCurrency] = useState(
    () => restoredTransfer?.request.sourceCurrencyCode ?? "EUR",
  );

  const [destinationCurrency, setDestinationCurrency] = useState(
    () => restoredTransfer?.request.destinationCurrencyCode ?? "GBP",
  );

  const [transferring, setTransferring] = useState(false);

  const [transferError, setTransferError] = useState(
    () =>
      restoredTransfer
        ? "A previous transfer is unresolved. Retry the original request."
        : "",
  );

  const [transferResult, setTransferResult] =
    useState<TransactionResponse | null>(null);

  // ========================================
  // Reversal State
  // ========================================

  const [reversing, setReversing] = useState(false);

  const [reversalError, setReversalError] = useState("");

  const [reversalResult, setReversalResult] =
    useState<TransactionResponse | null>(null);

  // ========================================
  // Idempotency & Request Locks
  // ========================================

  const pendingTransfer = useRef<PendingTransfer | null>(
    restoredTransfer,
  );

  const transferInProgress = useRef(false);
  const reversalInProgress = useRef(false);

  const reversalKeys = useRef<Map<string, string>>(new Map());

  const currencies = ["SGD", "USD", "EUR", "GBP", "JPY"];

  // ========================================
  // Load Account
  // ========================================

  useEffect(() => {
    let ignore = false;

    async function loadAccount() {
      try {
        const data = await getAccount(selectedAccountId);

        if (!ignore) {
          setAccount(data);
          setError("");
        }
      } catch (err) {
        if (!ignore) {
          setAccount(null);

          setError(
            err instanceof Error
              ? err.message
              : "Failed to load account",
          );
        }
      } finally {
        if (!ignore) {
          setLoading(false);
        }
      }
    }

    loadAccount();

    return () => {
      ignore = true;
    };
  }, [selectedAccountId, refreshKey]);

  // ========================================
  // Load Transaction History
  // ========================================

  useEffect(() => {
    let ignore = false;

    async function loadTransactions() {
      try {
        const data = await getTransactions(selectedAccountId);

        if (!ignore) {
          setTransactions(data);
          setHistoryError("");
        }
      } catch (err) {
        if (!ignore) {
          setTransactions([]);

          setHistoryError(
            err instanceof Error
              ? err.message
              : "Failed to load transactions",
          );
        }
      } finally {
        if (!ignore) {
          setHistoryLoading(false);
        }
      }
    }

    loadTransactions();

    return () => {
      ignore = true;
    };
  }, [selectedAccountId, refreshKey]);

  // ========================================
  // Refresh Account & Transactions
  // ========================================

  function refreshData() {
    setLoading(true);
    setHistoryLoading(true);

    setError("");
    setHistoryError("");

    setRefreshKey((previous) => previous + 1);
  }

  // ========================================
  // Account Search Handler
  // ========================================

  function handleAccountSearch(
    event: FormEvent<HTMLFormElement>,
  ) {
    event.preventDefault();

    const id = Number(accountId);

    if (
      !/^\d+$/.test(accountId.trim()) ||
      !Number.isSafeInteger(id) ||
      id <= 0
    ) {
      setError("Please enter a valid account ID");
      return;
    }

    setAccount(null);
    setTransactions([]);

    setReversalError("");
    setReversalResult(null);

    setSelectedAccountId(id);

    refreshData();
  }

  // ========================================
  // Transfer Handler
  // ========================================

  async function handleTransfer(
    event: FormEvent<HTMLFormElement>,
  ) {
    event.preventDefault();

    // Prevent concurrent financial requests
    if (
      transferInProgress.current ||
      reversalInProgress.current
    ) {
      return;
    }

    setTransferError("");
    setTransferResult(null);

    const senderId = Number(senderAccount);
    const receiverId = Number(receiverAccount);
    const sourceAmount = amount.trim();

    // Validate account IDs
    if (
      !/^\d+$/.test(senderAccount.trim()) ||
      !/^\d+$/.test(receiverAccount.trim()) ||
      !Number.isSafeInteger(senderId) ||
      !Number.isSafeInteger(receiverId) ||
      senderId <= 0 ||
      receiverId <= 0
    ) {
      setTransferError("Invalid account ID");
      return;
    }

    // Validate amount
    // Maximum 20 integer digits and 8 decimal places
    if (
      !/^\d{1,20}(\.\d{1,8})?$/.test(sourceAmount) ||
      !/[1-9]/.test(sourceAmount)
    ) {
      setTransferError("Please enter a valid positive amount");
      return;
    }

    // Build request DTO
    const request: TransferRequest = {
      senderAccountId: senderId,
      receiverAccountId: receiverId,
      sourceAmount,
      sourceCurrencyCode: sourceCurrency,
      destinationCurrencyCode: destinationCurrency,
    };

    // Preserve unresolved request
    if (
      pendingTransfer.current &&
      JSON.stringify(pendingTransfer.current.request) !==
        JSON.stringify(request)
    ) {
      setTransferError(
        "A previous request is unresolved. Retry the original request first.",
      );
      return;
    }

    // Check whether this is a retry
    const isRetry = pendingTransfer.current !== null;

    // Generate idempotency key for a new operation
    if (!pendingTransfer.current) {
      const pending: PendingTransfer = {
        request,
        key: crypto.randomUUID(),
      };

      // Persist request before sending it to the backend
      try {
        savePendingTransfer(pending);
        pendingTransfer.current = pending;
      } catch {
        setTransferError(
          "Unable to save transfer request. Please try again.",
        );
        return;
      }
    }

    transferInProgress.current = true;
    setTransferring(true);

    try {
      const result = await createTransfer(
        pendingTransfer.current.request,
        pendingTransfer.current.key,
      );

      setTransferResult(result);

      // Clear only after confirmed completion
      if (result.status === "COMPLETED") {
        clearPendingTransfer();
        pendingTransfer.current = null;
      }
    } catch (err) {
      setTransferError(
        err instanceof Error
          ? err.message
          : "Transfer request failed",
      );

      // Clear only a new request that was definitively rejected
      if (!isRetry && isDefinitiveTransferError(err)) {
        try {
          clearPendingTransfer();
          pendingTransfer.current = null;
        } catch {
          setTransferError(
            "Transfer rejected, but the pending request could not be cleared.",
          );
        }
      }

      // Preserve the original request and key
      // when the transaction outcome remains uncertain
    } finally {
      transferInProgress.current = false;
      setTransferring(false);

      refreshData();
    }
  }

  // ========================================
  // Reversal Eligibility
  // ========================================

  function canReverse(
    transaction: TransactionResponse,
  ): boolean {
    // Only TRANSFER transactions can be reversed
    if (transaction.transactionType !== "TRANSFER") {
      return false;
    }

    // Only COMPLETED transactions can be reversed
    if (transaction.status !== "COMPLETED") {
      return false;
    }

    // Check whether a reversal already exists
    const hasExistingReversal = transactions.some(
      (item) =>
        item.transactionType === "REVERSAL" &&
        item.originalEventId === transaction.eventId,
    );

    return !hasExistingReversal;
  }

  // ========================================
  // Reversal Handler
  // ========================================

  async function handleReversal(eventId: string) {
    if (
      reversalInProgress.current ||
      transferInProgress.current ||
      historyLoading
    ) {
      return;
    }

    // Validate current transaction eligibility
    const transaction = transactions.find(
      (item) => item.eventId === eventId,
    );

    if (!transaction || !canReverse(transaction)) {
      setReversalError(
        "This transaction cannot be reversed.",
      );
      return;
    }

    const confirmed = window.confirm(
      `Are you sure you want to reverse transaction ${eventId}?`,
    );

    if (!confirmed) {
      return;
    }

    setReversalError("");
    setReversalResult(null);

    // Reuse idempotency key for the same reversal
    let idempotencyKey = reversalKeys.current.get(eventId);

    if (!idempotencyKey) {
      idempotencyKey = crypto.randomUUID();

      reversalKeys.current.set(eventId, idempotencyKey);
    }

    reversalInProgress.current = true;
    setReversing(true);

    try {
      const result = await reverseTransaction(
        eventId,
        idempotencyKey,
      );

      setReversalResult(result);
    } catch (err) {
      setReversalError(
        err instanceof Error
          ? err.message
          : "Transaction reversal failed",
      );
    } finally {
      reversalInProgress.current = false;
      setReversing(false);

      refreshData();
    }
  }

  // ========================================
  // Dashboard UI
  // ========================================

  return (
    <main className="dashboard">
      {/* ==================================
          Header
      ================================== */}

      <header className="header">
        <h1>Financial Ledger System</h1>

        <p>Account and Transaction Management</p>
      </header>

      {/* ==================================
          Account Overview
      ================================== */}

      <section className="panel">
        <h2>Account Overview</h2>

        <form
          className="account-search"
          onSubmit={handleAccountSearch}
        >
          <input
            type="text"
            inputMode="numeric"
            aria-label="Account ID"
            value={accountId}
            onChange={(event) =>
              setAccountId(event.target.value)
            }
            placeholder="Enter account ID"
            required
          />

          <button
            type="submit"
            disabled={transferring || reversing}
          >
            Search Account
          </button>
        </form>

        {loading && <p>Loading account...</p>}

        {error && <p className="error-message">{error}</p>}

        {!loading && account && (
          <div>
            <h3>{account.accountName}</h3>

            <p>Account ID: {account.accountId}</p>

            {account.balances.length === 0 && (
              <p>No currency balances found.</p>
            )}

            {account.balances.map((balance) => (
              <div
                className="currency-section"
                key={balance.currencyCode}
              >
                <h3>{balance.currencyCode} Balance</h3>

                <div className="balance-grid">
                  <div className="card">
                    <p>Ledger Balance</p>

                    <h2>{balance.ledgerBalance}</h2>
                  </div>

                  <div className="card">
                    <p>Available Balance</p>

                    <h2>{balance.availableBalance}</h2>
                  </div>

                  <div className="card">
                    <p>Held Balance</p>

                    <h2>{balance.heldBalance}</h2>
                  </div>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      {/* ==================================
          Money Transfer
      ================================== */}

      <section className="panel">
        <h2>Money Transfer</h2>

        <form onSubmit={handleTransfer}>
          <fieldset disabled={transferring || reversing}>
            <div className="form-grid">
              <label>
                Sender Account ID

                <input
                  type="text"
                  inputMode="numeric"
                  value={senderAccount}
                  onChange={(event) =>
                    setSenderAccount(event.target.value)
                  }
                  placeholder="Enter sender account ID"
                  required
                />
              </label>

              <label>
                Receiver Account ID

                <input
                  type="text"
                  inputMode="numeric"
                  value={receiverAccount}
                  onChange={(event) =>
                    setReceiverAccount(event.target.value)
                  }
                  placeholder="Enter receiver account ID"
                  required
                />
              </label>

              <label>
                Source Amount

                <input
                  type="text"
                  inputMode="decimal"
                  value={amount}
                  onChange={(event) =>
                    setAmount(event.target.value)
                  }
                  placeholder="0.00"
                  required
                />
              </label>

              <label>
                Source Currency

                <select
                  value={sourceCurrency}
                  onChange={(event) =>
                    setSourceCurrency(event.target.value)
                  }
                >
                  {currencies.map((code) => (
                    <option key={code} value={code}>
                      {code}
                    </option>
                  ))}
                </select>
              </label>

              <label>
                Destination Currency

                <select
                  value={destinationCurrency}
                  onChange={(event) =>
                    setDestinationCurrency(event.target.value)
                  }
                >
                  {currencies.map((code) => (
                    <option key={code} value={code}>
                      {code}
                    </option>
                  ))}
                </select>
              </label>
            </div>

            <button
              type="submit"
              disabled={transferring || reversing}
            >
              {transferring
                ? "Processing..."
                : "Submit Transfer"}
            </button>
          </fieldset>
        </form>

        {/* Transfer Error */}

        {transferError && (
          <p className="error-message">{transferError}</p>
        )}

        {/* Transfer Result */}

        {transferResult && (
          <div className="transfer-result">
            <h3>Transaction Result</h3>

            <p>
              <strong>Event ID:</strong>{" "}
              {transferResult.eventId}
            </p>

            <p>
              <strong>Transaction Type:</strong>{" "}
              {transferResult.transactionType}
            </p>

            <p>
              <strong>Status:</strong>{" "}

              <span
                className={`status ${transferResult.status.toLowerCase()}`}
              >
                {transferResult.status}
              </span>
            </p>

            <p>
              <strong>Sender Account:</strong>{" "}
              {transferResult.senderAccountId}
            </p>

            <p>
              <strong>Receiver Account:</strong>{" "}
              {transferResult.receiverAccountId}
            </p>

            <p>
              <strong>Source Amount:</strong>{" "}
              {transferResult.sourceAmount}{" "}
              {transferResult.sourceCurrencyCode}
            </p>

            <p>
              <strong>Exchange Rate:</strong>{" "}
              {transferResult.exchangeRate ?? "--"}
            </p>

            <p>
              <strong>Destination Amount:</strong>{" "}
              {transferResult.destinationAmount ?? "--"}{" "}
              {transferResult.destinationCurrencyCode}
            </p>

            <p>
              <strong>Retry Count:</strong>{" "}
              {transferResult.retryCount}
            </p>

            <p>
              <strong>Created At:</strong>{" "}
              {transferResult.createdAt}
            </p>

            {transferResult.errorCode && (
              <p className="error-message">
                Error Code: {transferResult.errorCode}
              </p>
            )}
          </div>
        )}
      </section>

      {/* ==================================
          Transaction History
      ================================== */}

      <section className="panel">
        <h2>Transaction History</h2>

        <p>Account ID: {selectedAccountId}</p>

        <button
          type="button"
          onClick={refreshData}
          disabled={
            historyLoading || transferring || reversing
          }
        >
          Refresh
        </button>

        {/* History Loading */}

        {historyLoading && <p>Loading transactions...</p>}

        {/* History Error */}

        {historyError && (
          <p className="error-message">{historyError}</p>
        )}

        {/* Reversal Error */}

        {reversalError && (
          <p className="error-message">{reversalError}</p>
        )}

        {/* Reversal Result */}

        {reversalResult && (
          <div className="transfer-result">
            <h3>Reversal Result</h3>

            <p>
              <strong>Event ID:</strong>{" "}
              {reversalResult.eventId}
            </p>

            <p>
              <strong>Original Event ID:</strong>{" "}
              {reversalResult.originalEventId}
            </p>

            <p>
              <strong>Status:</strong>{" "}

              <span
                className={`status ${reversalResult.status.toLowerCase()}`}
              >
                {reversalResult.status}
              </span>
            </p>

            <p>
              <strong>Sender Account:</strong>{" "}
              {reversalResult.senderAccountId}
            </p>

            <p>
              <strong>Receiver Account:</strong>{" "}
              {reversalResult.receiverAccountId}
            </p>

            <p>
              <strong>Source Amount:</strong>{" "}
              {reversalResult.sourceAmount}{" "}
              {reversalResult.sourceCurrencyCode}
            </p>

            <p>
              <strong>Exchange Rate:</strong>{" "}
              {reversalResult.exchangeRate ?? "--"}
            </p>

            <p>
              <strong>Destination Amount:</strong>{" "}
              {reversalResult.destinationAmount ?? "--"}{" "}
              {reversalResult.destinationCurrencyCode}
            </p>

            {reversalResult.errorCode && (
              <p className="error-message">
                Error Code: {reversalResult.errorCode}
              </p>
            )}
          </div>
        )}

        {/* Empty Transaction History */}

        {!historyLoading &&
          !historyError &&
          transactions.length === 0 && (
            <p>No transactions found.</p>
          )}

        {/* Transaction Table */}

        {!historyLoading &&
          !historyError &&
          transactions.length > 0 && (
            <div className="table-container">
              <table className="transaction-table">
                <thead>
                  <tr>
                    <th>Event ID</th>
                    <th>Original Event ID</th>
                    <th>Type</th>
                    <th>Sender</th>
                    <th>Receiver</th>
                    <th>Source Amount</th>
                    <th>Exchange Rate</th>
                    <th>Destination Amount</th>
                    <th>Status</th>
                    <th>Error Code</th>
                    <th>Created At</th>
                    <th>Action</th>
                  </tr>
                </thead>

                <tbody>
                  {transactions.map((transaction) => (
                    <tr key={transaction.eventId}>
                      <td title={transaction.eventId}>
                        {transaction.eventId.slice(0, 8)}...
                      </td>

                      <td
                        title={
                          transaction.originalEventId ?? ""
                        }
                      >
                        {transaction.originalEventId
                          ? `${transaction.originalEventId.slice(0, 8)}...`
                          : "--"}
                      </td>

                      <td>{transaction.transactionType}</td>

                      <td>{transaction.senderAccountId}</td>

                      <td>{transaction.receiverAccountId}</td>

                      <td>
                        {transaction.sourceAmount}{" "}
                        {transaction.sourceCurrencyCode}
                      </td>

                      <td>
                        {transaction.exchangeRate ?? "--"}
                      </td>

                      <td>
                        {transaction.destinationAmount ?? "--"}{" "}
                        {transaction.destinationCurrencyCode}
                      </td>

                      <td>
                        <span
                          className={`status ${transaction.status.toLowerCase()}`}
                        >
                          {transaction.status}
                        </span>
                      </td>

                      <td>
                        {transaction.errorCode ?? "--"}
                      </td>

                      <td>
                        {transaction.createdAt
                          .replace("T", " ")
                          .slice(0, 19)}
                      </td>

                      <td>
                        {canReverse(transaction) ? (
                          <button
                            type="button"
                            className="reverse-button"
                            disabled={
                              reversing ||
                              transferring ||
                              historyLoading
                            }
                            onClick={() =>
                              handleReversal(
                                transaction.eventId,
                              )
                            }
                          >
                            {reversing
                              ? "Processing..."
                              : "Reverse"}
                          </button>
                        ) : (
                          <span>--</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
      </section>

      <LedgerVerification />

      <MonthlyReconciliation />
    </main>
  );
}

export default App;