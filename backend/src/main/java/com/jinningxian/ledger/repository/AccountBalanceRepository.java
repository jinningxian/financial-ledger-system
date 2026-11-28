package com.jinningxian.ledger.repository;

import com.jinningxian.ledger.entity.AccountBalance;
import com.jinningxian.ledger.entity.AccountBalanceId;
import com.jinningxian.ledger.projection.HistoricalClosingBalanceProjection;
import com.jinningxian.ledger.projection.LedgerVerificationProjection;
import com.jinningxian.ledger.projection.MonthlyReconciliationProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public interface AccountBalanceRepository extends JpaRepository<AccountBalance, AccountBalanceId> {
    List<AccountBalance> findAllById_AccountId(Long accountId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE AccountBalance ab
                SET ab.availableBalance = ab.availableBalance - :amount,
                        ab.updatedAt = CURRENT_TIMESTAMP
                                WHERE ab.id.accountId = :accountId
                                        AND ab.id.currencyCode = :currencyCode
                                                AND ab.availableBalance >= :amount
                                                        AND :amount > 0
        """)
    int reserveBalance(
            @Param("accountId") Long accountId,
            @Param("currencyCode") String currencyCode,
            @Param("amount") BigDecimal amount
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE AccountBalance ab
                        SET ab.ledgerBalance = ab.ledgerBalance - :amount,
                                ab.updatedAt = CURRENT_TIMESTAMP
                                        WHERE ab.id.accountId = :accountId
                                                AND ab.id.currencyCode = :currencyCode
                                                        AND ab.ledgerBalance - ab.availableBalance >= :amount
                                                                AND :amount > 0
        """)
    int captureBalance(
            @Param("accountId") Long accountId,
            @Param("currencyCode") String currencyCode,
            @Param("amount") BigDecimal amount
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE AccountBalance ab
                SET ab.availableBalance = ab.availableBalance + :amount,
                        ab.updatedAt = CURRENT_TIMESTAMP
                                WHERE ab.id.accountId = :accountId
                                        AND ab.id.currencyCode = :currencyCode
                                                AND ab.ledgerBalance - ab.availableBalance >= :amount
                                                        AND :amount > 0
        """)
    int releaseBalance(
            @Param("accountId") Long accountId,
            @Param("currencyCode") String currencyCode,
            @Param("amount") BigDecimal amount
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE AccountBalance ab
                SET ab.ledgerBalance = ab.ledgerBalance + :amount,
                        ab.availableBalance = ab.availableBalance + :amount,
                        ab.updatedAt = CURRENT_TIMESTAMP
                                WHERE ab.id.accountId = :accountId
                                        AND ab.id.currencyCode = :currencyCode
                                                AND :amount > 0
        """)
    int creditBalance(
            @Param("accountId") Long accountId,
            @Param("currencyCode") String currencyCode,
            @Param("amount") BigDecimal amount
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
        INSERT INTO account_balances (
                account_id, currency_code, opening_balance, ledger_balance, available_balance
                )
                VALUES (:accountId, :currencyCode, 0, 0, 0)
                               ON CONFLICT (account_id, currency_code)
                                       DO NOTHING
                """, nativeQuery = true)
    int createAccountBalanceIFNotExist(
            @Param("accountId") Long accountId,
            @Param("currencyCode") String currencyCode
    );

    @Query(value = """
            WITH incoming AS (
                SELECT
                    receiver_account_id AS account_id,
                    destination_currency_code AS currency_code,
                    SUM(destination_amount) AS total_incoming
                FROM transactions
                WHERE status = 'COMPLETED'
                GROUP BY receiver_account_id, destination_currency_code
            ),

            outgoing AS (
                SELECT
                    sender_account_id AS account_id,
                    source_currency_code AS currency_code,
                    SUM(source_amount) AS total_outgoing
                FROM transactions
                WHERE status = 'COMPLETED'
                GROUP BY sender_account_id, source_currency_code
            ),

            held AS (
                SELECT
                    sender_account_id AS account_id,
                    sender_currency_code AS currency_code,
                    SUM(amount) AS total_held
                FROM held_balance
                WHERE status = 'HELD'
                GROUP BY sender_account_id, sender_currency_code
            )

            SELECT
                ab.account_id AS "accountId",
                ab.currency_code AS "currencyCode",
                ab.opening_balance AS "openingBalance",

                COALESCE(i.total_incoming, 0) AS "totalIncoming",
                COALESCE(o.total_outgoing, 0) AS "totalOutgoing",
                COALESCE(h.total_held, 0) AS "totalHeld",

                ab.ledger_balance AS "ledgerBalance",
                ab.available_balance AS "availableBalance",

                ab.opening_balance
                    + COALESCE(i.total_incoming, 0)
                    - COALESCE(o.total_outgoing, 0)
                    AS "expectedLedgerBalance",

                ab.opening_balance
                    + COALESCE(i.total_incoming, 0)
                    - COALESCE(o.total_outgoing, 0)
                    - COALESCE(h.total_held, 0)
                    AS "expectedAvailableBalance"

            FROM account_balances ab

            LEFT JOIN incoming i
                ON ab.account_id = i.account_id
                AND ab.currency_code = i.currency_code

            LEFT JOIN outgoing o
                ON ab.account_id = o.account_id
                AND ab.currency_code = o.currency_code

            LEFT JOIN held h
                ON ab.account_id = h.account_id
                AND ab.currency_code = h.currency_code

            ORDER BY ab.account_id, ab.currency_code
            """, nativeQuery = true)
    List<LedgerVerificationProjection> verifyLedger();


    @Query(value = """

            WITH period AS (
            SELECT
                CAST(:startDate AS TIMESTAMP) AS start_date,
                CAST(:endDate AS TIMESTAMP) AS end_date
        ),

        incoming AS (
            SELECT
                receiver_account_id AS account_id,
                destination_currency_code AS currency_code,

                SUM(destination_amount) FILTER (
                    WHERE updated_at < p.start_date
                ) AS prior_incoming,

                SUM(destination_amount) FILTER (
                    WHERE updated_at >= p.start_date
                    AND updated_at < p.end_date
                ) AS monthly_incoming

            FROM transactions
            CROSS JOIN period p
            WHERE status = 'COMPLETED'
            AND updated_at < p.end_date

            GROUP BY receiver_account_id,
                     destination_currency_code
        ),

        outgoing AS (
            SELECT
                sender_account_id AS account_id,
                source_currency_code AS currency_code,

                SUM(source_amount) FILTER (
                    WHERE updated_at < p.start_date
                ) AS prior_outgoing,

                SUM(source_amount) FILTER (
                    WHERE updated_at >= p.start_date
                    AND updated_at < p.end_date
                ) AS monthly_outgoing

            FROM transactions
            CROSS JOIN period p
            WHERE status = 'COMPLETED'
            AND updated_at < p.end_date

            GROUP BY sender_account_id,
                     source_currency_code
        )

        SELECT
            ab.account_id AS "accountId",
            ab.currency_code AS "currencyCode",

            ab.opening_balance
                + COALESCE(i.prior_incoming, 0)
                - COALESCE(o.prior_outgoing, 0)
                AS "monthlyOpeningBalance",

            COALESCE(i.monthly_incoming, 0)
                AS "monthlyIncoming",

            COALESCE(o.monthly_outgoing, 0)
                AS "monthlyOutgoing",

            ab.opening_balance
                + COALESCE(i.prior_incoming, 0)
                - COALESCE(o.prior_outgoing, 0)
                + COALESCE(i.monthly_incoming, 0)
                - COALESCE(o.monthly_outgoing, 0)
                AS "expectedClosingBalance",

            ab.ledger_balance AS "currentLedgerBalance",

            mbs.closing_ledger_balance
                AS "historicalClosingBalance"

        FROM account_balances ab

        CROSS JOIN period p

        LEFT JOIN incoming i
            ON ab.account_id = i.account_id
            AND ab.currency_code = i.currency_code

        LEFT JOIN outgoing o
            ON ab.account_id = o.account_id
            AND ab.currency_code = o.currency_code

        LEFT JOIN monthly_balance_snapshots mbs
            ON ab.account_id = mbs.account_id
            AND ab.currency_code = mbs.currency_code
            AND mbs.snapshot_year = EXTRACT(YEAR FROM p.start_date)
            AND mbs.snapshot_month = EXTRACT(MONTH FROM p.start_date)

        WHERE ab.created_at < p.end_date

        ORDER BY ab.account_id, ab.currency_code
    """, nativeQuery = true)
    List<MonthlyReconciliationProjection> reconcileMonthly(
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

    @Modifying
    @Query(value = """
            LOCK TABLE account_balances IN SHARE ROW EXCLUSIVE MODE
                        """, nativeQuery = true)
    void lockAccountBalanceForSnapshot();

    @Query(value = """
        SELECT account_id
        FROM account_balances
        WHERE account_id = :accountId
          AND currency_code = :currencyCode
        FOR NO KEY UPDATE
        """, nativeQuery = true)
    List<Long> lockBalanceRow(
            @Param("accountId") Long accountId,
            @Param("currencyCode") String currencyCode
    );

    @Query(value = """
        WITH movements AS (
            SELECT
                receiver_account_id AS account_id,
                destination_currency_code AS currency_code,
                destination_amount AS incoming,
                0 AS outgoing
            FROM transactions
            WHERE status = 'COMPLETED'
              AND updated_at >= :cutoff

            UNION ALL

            SELECT
                sender_account_id AS account_id,
                source_currency_code AS currency_code,
                0 AS incoming,
                source_amount AS outgoing
            FROM transactions
            WHERE status = 'COMPLETED'
              AND updated_at >= :cutoff
        ),

        net AS (
            SELECT
                account_id,
                currency_code,
                SUM(incoming) AS total_incoming,
                SUM(outgoing) AS total_outgoing
            FROM movements
            GROUP BY account_id, currency_code
        )

        SELECT
            ab.account_id AS "accountId",
            ab.currency_code AS "currencyCode",

            ab.ledger_balance
                - COALESCE(n.total_incoming, 0)
                + COALESCE(n.total_outgoing, 0)
                AS "closingLedgerBalance",

            ab.available_balance
                - COALESCE(n.total_incoming, 0)
                + COALESCE(n.total_outgoing, 0)
                AS "closingAvailableBalance"

        FROM account_balances ab

        LEFT JOIN net n
            ON ab.account_id = n.account_id
            AND ab.currency_code = n.currency_code

        WHERE ab.created_at < :cutoff

        ORDER BY ab.account_id, ab.currency_code
        """, nativeQuery = true)
    List<HistoricalClosingBalanceProjection> findClosingBalancesAsOf(
            @Param("cutoff") LocalDateTime cutoff
    );
}
