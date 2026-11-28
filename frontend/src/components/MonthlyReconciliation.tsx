import { useState } from "react";
import type { FormEvent } from "react";

import type { MonthlyReconciliationResponse } from "../types/ledger";

import { reconcileMonthly } from "../services/ledgerApi";

function MonthlyReconciliation() {
  const [year, setYear] = useState(String(new Date().getFullYear()));

  const [month, setMonth] = useState(String(new Date().getMonth() + 1));

  const [results, setResults] = useState<MonthlyReconciliationResponse[]>([]);

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [hasRun, setHasRun] = useState(false);

  const [selectedPeriod, setSelectedPeriod] = useState("");

  async function handleReconciliation(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    if (loading) {
      return;
    }

    setError("");

    const selectedYear = Number(year);
    const selectedMonth = Number(month);

    if (
      !Number.isInteger(selectedYear) ||
      selectedYear < 1 ||
      selectedYear > 9999 ||
      !Number.isInteger(selectedMonth) ||
      selectedMonth < 1 ||
      selectedMonth > 12
    ) {
      setError("Please enter a valid year and month");
      return;
    }

    setLoading(true);
    setResults([]);
    setHasRun(false);

    try {
      const data = await reconcileMonthly(selectedYear, selectedMonth);

      setResults(data);

      setSelectedPeriod(
        `${selectedYear}-${String(selectedMonth).padStart(2, "0")}`,
      );

      setHasRun(true);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Monthly reconciliation failed",
      );
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="panel">
      <h2>Monthly Reconciliation</h2>

      <p>Reconcile account balances for a selected month.</p>

      <form onSubmit={handleReconciliation}>
        <fieldset disabled={loading}>
          <div className="form-grid">
            <label>
              Year
              <input
                type="number"
                min="1"
                max="9999"
                step="1"
                value={year}
                onChange={(event) => setYear(event.target.value)}
                required
              />
            </label>

            <label>
              Month
              <select
                value={month}
                onChange={(event) => setMonth(event.target.value)}
              >
                {Array.from({ length: 12 }, (_, index) => index + 1).map(
                  (value) => (
                    <option key={value} value={value}>
                      {value}
                    </option>
                  ),
                )}
              </select>
            </label>
          </div>

          <button type="submit" disabled={loading}>
            {loading ? "Reconciling..." : "Run Reconciliation"}
          </button>
        </fieldset>
      </form>

      {error && <p className="error-message">{error}</p>}

      {hasRun && (
        <p>
          <strong>Period:</strong> {selectedPeriod}
        </p>
      )}

      {hasRun && results.length === 0 && (
        <p>No reconciliation records found.</p>
      )}

      {hasRun && results.length > 0 && (
        <div className="table-container">
          <table className="transaction-table">
            <thead>
              <tr>
                <th>Account ID</th>
                <th>Currency</th>
                <th>Opening Balance</th>
                <th>Incoming</th>
                <th>Outgoing</th>
                <th>Expected Closing</th>
                <th>Actual Closing</th>
                <th>Discrepancy</th>
                <th>Consistent</th>
                <th>Status</th>
              </tr>
            </thead>

            <tbody>
              {results.map((item) => (
                <tr
                  key={`${item.accountId}-${item.currencyCode}-${item.year}-${item.month}`}
                >
                  <td>{item.accountId}</td>
                  <td>{item.currencyCode}</td>
                  <td>{item.monthlyOpeningBalance ?? "--"}</td>
                  <td>{item.monthlyIncoming ?? "--"}</td>
                  <td>{item.monthlyOutgoing ?? "--"}</td>
                  <td>{item.expectedClosingBalance ?? "--"}</td>
                  <td>{item.actualClosingBalance ?? "--"}</td>
                  <td>{item.discrepancy ?? "--"}</td>

                  <td>
                    <span
                      className={
                        item.consistent === null
                          ? "status"
                          : item.consistent
                            ? "status completed"
                            : "status failed"
                      }
                    >
                      {item.consistent === null
                        ? "N/A"
                        : item.consistent
                          ? "YES"
                          : "NO"}
                    </span>
                  </td>

                  <td>{item.reconciliationStatus}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

export default MonthlyReconciliation;
