import { useState } from "react";

import type { LedgerVerificationResponse } from "../types/ledger";

import { verifyLedger } from "../services/ledgerApi";

function LedgerVerification() {
  const [results, setResults] = useState<LedgerVerificationResponse[]>([]);

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [hasRun, setHasRun] = useState(false);

  async function handleVerification() {
    if (loading) {
      return;
    }

    setLoading(true);
    setError("");
    setResults([]);
    setHasRun(false);

    try {
      const data = await verifyLedger();

      setResults(data);
      setHasRun(true);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Ledger verification failed",
      );
    } finally {
      setLoading(false);
    }
  }

  const consistentCount = results.filter((item) => item.consistent).length;

  const inconsistentCount = results.filter((item) => !item.consistent).length;

  return (
    <section className="panel">
      <h2>Ledger Verification</h2>

      <p>Verify account balance and ledger consistency.</p>

      <button type="button" onClick={handleVerification} disabled={loading}>
        {loading ? "Verifying..." : "Verify Ledger"}
      </button>

      {error && <p className="error-message">{error}</p>}

      {hasRun && results.length === 0 && <p>No ledger records found.</p>}

      {hasRun && results.length > 0 && (
        <>
          <div className="balance-grid summary-grid">
            <div className="card">
              <p>Total Records</p>
              <h2>{results.length}</h2>
            </div>

            <div className="card">
              <p>Consistent</p>
              <h2 className="positive-text">{consistentCount}</h2>
            </div>

            <div className="card">
              <p>Inconsistent</p>
              <h2 className="negative-text">{inconsistentCount}</h2>
            </div>
          </div>

          <div className="table-container">
            <table className="transaction-table">
              <thead>
                <tr>
                  <th>Account ID</th>
                  <th>Currency</th>
                  <th>Opening Balance</th>
                  <th>Incoming</th>
                  <th>Outgoing</th>
                  <th>Held</th>
                  <th>Ledger Balance</th>
                  <th>Expected Ledger</th>
                  <th>Available Balance</th>
                  <th>Expected Available</th>
                  <th>Ledger Discrepancy</th>
                  <th>Available Discrepancy</th>
                  <th>Result</th>
                </tr>
              </thead>

              <tbody>
                {results.map((item) => (
                  <tr key={`${item.accountId}-${item.currencyCode}`}>
                    <td>{item.accountId}</td>
                    <td>{item.currencyCode}</td>
                    <td>{item.openingBalance}</td>
                    <td>{item.totalIncoming}</td>
                    <td>{item.totalOutgoing}</td>
                    <td>{item.totalHeld}</td>
                    <td>{item.ledgerBalance}</td>
                    <td>{item.expectedLedgerBalance}</td>
                    <td>{item.availableBalance}</td>
                    <td>{item.expectedAvailableBalance}</td>
                    <td>{item.ledgerDiscrepancy}</td>
                    <td>{item.availableDiscrepancy}</td>

                    <td>
                      <span
                        className={
                          item.consistent ? "status completed" : "status failed"
                        }
                      >
                        {item.consistent ? "CONSISTENT" : "INCONSISTENT"}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  );
}

export default LedgerVerification;
