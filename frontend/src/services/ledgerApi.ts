import type {
  AccountResponse,
  TransactionResponse,
  TransferRequest,
  ErrorResponse,
  LedgerVerificationResponse,
  MonthlyReconciliationResponse,
} from "../types/ledger";

const BASE_URL = "/api";

// =========================
// Get Account
// =========================

export async function getAccount(accountId: number): Promise<AccountResponse> {
  const response = await fetch(`${BASE_URL}/accounts/${accountId}`);

  if (!response.ok) {
    throw new Error(`Failed to fetch account: ${response.status}`);
  }

  return response.json();
}

// =========================
// Get Transaction History
// =========================

export async function getTransactions(
  accountId: number,
): Promise<TransactionResponse[]> {
  const response = await fetch(
    `${BASE_URL}/accounts/${accountId}/transactions`,
  );

  if (!response.ok) {
    throw new Error(`Failed to fetch transactions: ${response.status}`);
  }

  return response.json();
}

// =========================
// Create Transfer
// =========================

export async function createTransfer(
  request: TransferRequest,
  idempotencyKey: string,
): Promise<TransactionResponse> {
  const response = await fetch(`${BASE_URL}/transactions`, {
    method: "POST",

    headers: {
      "Content-Type": "application/json",
      "Idempotency-Key": idempotencyKey,
    },

    body: JSON.stringify(request),
  });

  if (!response.ok) {
    const error: ErrorResponse | null = await response.json().catch(() => null);

    throw new Error(
      error?.message ?? `Transfer request failed: ${response.status}`,
    );
  }

  return response.json();
}

export async function reverseTransaction(
  eventId: string,
  idempotencyKey: string,
): Promise<TransactionResponse> {
  const response = await fetch(`${BASE_URL}/transactions/${eventId}/reversal`, {
    method: "POST",

    headers: {
      "Idempotency-Key": idempotencyKey,
    },
  });

  if (!response.ok) {
    const error: ErrorResponse | null = await response.json().catch(() => null);

    throw new Error(error?.message ?? `Reversal failed: ${response.status}`);
  }

  return response.json();
}

export async function verifyLedger(): Promise<LedgerVerificationResponse[]> {
  const response = await fetch(`${BASE_URL}/ledger/verification`);

  if (!response.ok) {
    const error: ErrorResponse | null = await response.json().catch(() => null);

    throw new Error(
      error?.message ?? `Ledger verification failed: ${response.status}`,
    );
  }

  return response.json();
}

export async function reconcileMonthly(
  year: number,
  month: number,
): Promise<MonthlyReconciliationResponse[]> {
  const response = await fetch(
    `${BASE_URL}/ledger/reconciliation?year=${year}&month=${month}`,
  );

  if (!response.ok) {
    const error: ErrorResponse | null = await response.json().catch(() => null);

    throw new Error(
      error?.message ?? `Monthly reconciliation failed: ${response.status}`,
    );
  }

  return response.json();
}
