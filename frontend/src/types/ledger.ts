// Monetary values returned by the backend
export type DecimalValue = number | string;

// Account Balance
export interface AccountBalanceResponse {
  currencyCode: string;
  openingBalance: DecimalValue;
  ledgerBalance: DecimalValue;
  availableBalance: DecimalValue;
  heldBalance: DecimalValue;
}

// Account Details
export interface AccountResponse {
  accountId: number;
  accountName: string;
  balances: AccountBalanceResponse[];
  createdAt: string;
  updatedAt: string;
}

// Transfer Request
export interface TransferRequest {
  senderAccountId: number;
  receiverAccountId: number;
  sourceAmount: string;
  sourceCurrencyCode: string;
  destinationCurrencyCode: string;
}

// Transaction Details
export interface TransactionResponse {
  eventId: string;
  transactionType: string;
  originalEventId: string | null;

  senderAccountId: number;
  receiverAccountId: number;

  sourceAmount: DecimalValue;
  sourceCurrencyCode: string;

  exchangeRate: DecimalValue | null;

  destinationAmount: DecimalValue | null;
  destinationCurrencyCode: string;

  status: string;
  errorCode: string | null;
  retryCount: number;

  createdAt: string;
  updatedAt: string;
}

// API Error
export interface ErrorResponse {
  errorCode: string;
  message: string;
  timestamp: string;
}

// Ledger Verification
export interface LedgerVerificationResponse {
  accountId: number;
  currencyCode: string;

  openingBalance: DecimalValue;
  totalIncoming: DecimalValue;
  totalOutgoing: DecimalValue;
  totalHeld: DecimalValue;

  availableBalance: DecimalValue;
  ledgerBalance: DecimalValue;

  expectedLedgerBalance: DecimalValue;
  expectedAvailableBalance: DecimalValue;

  ledgerDiscrepancy: DecimalValue;
  availableDiscrepancy: DecimalValue;

  consistent: boolean;
}

// Monthly Reconciliation
export interface MonthlyReconciliationResponse {
  accountId: number;
  currencyCode: string;

  year: number;
  month: number;

  monthlyOpeningBalance: DecimalValue;
  monthlyIncoming: DecimalValue;
  monthlyOutgoing: DecimalValue;

  expectedClosingBalance: DecimalValue;
  actualClosingBalance: DecimalValue | null;
  discrepancy: DecimalValue | null;

  consistent: boolean | null;
  reconciliationStatus: string;
}


export type TransactionStatus =
  "PENDING" | "PROCESSING" | "COMPLETED" | "FAILED" | "CANCELLED";

export type TransactionType = "TRANSFER" | "REVERSAL";
