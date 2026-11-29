import type {
  AccountResponse,
  TransactionResponse,
  TransferRequest,
  ErrorResponse,
  LedgerVerificationResponse,
  MonthlyReconciliationResponse,
} from "../types/ledger";

import { parse } from "lossless-json";

const BASE_URL = "/api";

const decimalFields = new Set([
  "openingBalance",
  "ledgerBalance",
  "availableBalance",
  "heldBalance",
  "sourceAmount",
  "destinationAmount",
  "exchangeRate",
  "totalIncoming",
  "totalOutgoing",
  "totalHeld",
  "expectedLedgerBalance",
  "expectedAvailableBalance",
  "ledgerDiscrepancy",
  "availableDiscrepancy",
  "monthlyOpeningBalance",
  "monthlyIncoming",
  "monthlyOutgoing",
  "expectedClosingBalance",
  "actualClosingBalance",
  "discrepancy",
]);

async function parseResponse<T>(
    response: Response,
  ): Promise<T> {
    const text = await response.text();

    return parse(text, (key, value) => {
      if (
        typeof value === "object" &&
        value !== null &&
        "isLosslessNumber" in value &&
        value.isLosslessNumber === true
      ) {
        const raw = String(value);

        if (decimalFields.has(key)) {
          return raw;
        }

        const number = Number(raw);

        if (!Number.isSafeInteger(number)) {
          throw new Error(`Unsafe numeric value: ${key}`);
        }

        return number;
      }

      return value;
    }) as T;
  }

export class ApiError extends Error {
  public readonly status: number;
  public readonly errorCode: string | null;

  constructor(
    message: string,
    status: number,
    errorCode: string | null = null,
  ) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.errorCode = errorCode;
  }
}


// =========================
// Get Account
// =========================

export async function getAccount(accountId: number): Promise<AccountResponse> {
  const response = await fetch(`${BASE_URL}/accounts/${accountId}`);

  if (!response.ok) {
    throw new Error(`Failed to fetch account: ${response.status}`);
  }

  return parseResponse<AccountResponse>(response);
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

  return parseResponse<TransactionResponse[]>(response);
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
    const error: ErrorResponse | null = await response
      .json()
      .catch(() => null);

    throw new ApiError(
      error?.message ?? `Transfer request failed: ${response.status}`,
      response.status,
      error?.errorCode ?? null,
    );
  }

  return parseResponse<TransactionResponse>(response);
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

  return parseResponse<TransactionResponse>(response);
}

export async function verifyLedger(): Promise<LedgerVerificationResponse[]> {
  const response = await fetch(`${BASE_URL}/ledger/verification`);

  if (!response.ok) {
    const error: ErrorResponse | null = await response.json().catch(() => null);

    throw new Error(
      error?.message ?? `Ledger verification failed: ${response.status}`,
    );
  }

  return parseResponse<LedgerVerificationResponse[]>(response);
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

  return parseResponse<MonthlyReconciliationResponse[]>(response);
}
