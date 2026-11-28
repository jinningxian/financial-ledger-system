package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.MonthlyBalanceSnapshotResponse;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import com.jinningxian.ledger.repository.MonthlyBalanceSnapshotRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/financial_ledger_test",
        "ledger.reconciliation.snapshot-cron=-"
})
@Transactional
class MonthlyBalanceSnapshotIntegrationTest {

    @Autowired
    private MonthlyBalanceSnapshotService monthlyBalanceSnapshotService;

    @Autowired
    private AccountBalanceRepository accountBalanceRepository;

    @Autowired
    private MonthlyBalanceSnapshotRepository monthlyBalanceSnapshotRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @TestConfiguration
    static class FixedClockConfig {

        @Bean
        @Primary
        public Clock testClock() {

            ZoneId zoneId = ZoneId.of("Asia/Singapore");

            LocalDateTime fixedTime =
                    LocalDateTime.of(2026, 12, 1, 0, 0, 30);

            return Clock.fixed(
                    fixedTime.atZone(zoneId).toInstant(),
                    zoneId
            );
        }
    }

    @Test
    void shouldCreateAndPersistMonthlySnapshots() {

        assertEquals(
                "financial_ledger_test",
                jdbcTemplate.queryForObject(
                        "SELECT current_database()",
                        String.class
                )
        );

        long expectedCount = accountBalanceRepository.count();

        assertTrue(expectedCount > 0);

        assertTrue(monthlyBalanceSnapshotRepository
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11)
                .isEmpty());

        List<MonthlyBalanceSnapshotResponse> snapshots =
                monthlyBalanceSnapshotService
                        .createMonthlySnapshots(2026, 11);

        assertEquals(expectedCount, snapshots.size());

        Long persistedCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM monthly_balance_snapshots
                WHERE snapshot_year = 2026
                AND snapshot_month = 11
                """,
                Long.class
        );

        assertEquals(expectedCount, persistedCount.longValue());

        Long mismatchCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM monthly_balance_snapshots mbs
                JOIN account_balances ab
                    ON mbs.account_id = ab.account_id
                    AND mbs.currency_code = ab.currency_code
                WHERE mbs.snapshot_year = 2026
                AND mbs.snapshot_month = 11
                AND (
                    mbs.closing_ledger_balance <> ab.ledger_balance
                    OR mbs.closing_available_balance <> ab.available_balance
                )
                """,
                Long.class
        );

        assertEquals(0L, mismatchCount.longValue());

        List<MonthlyBalanceSnapshotResponse> repeatedSnapshots =
                monthlyBalanceSnapshotService
                        .createMonthlySnapshots(2026, 11);

        assertEquals(expectedCount, repeatedSnapshots.size());

        Long finalCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM monthly_balance_snapshots
                WHERE snapshot_year = 2026
                AND snapshot_month = 11
                """,
                Long.class
        );

        assertEquals(expectedCount, finalCount.longValue());
    }



    @Test
    void shouldReconstructMonthEndBalancesAfterCutoff() {

        assertEquals(
                "financial_ledger_test",
                jdbcTemplate.queryForObject(
                        "SELECT current_database()",
                        String.class
                )
        );

        assertTrue(monthlyBalanceSnapshotRepository
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11)
                .isEmpty());

        // Create isolated test accounts.
        Long accountA = createTestAccount("Snapshot Test A");
        Long accountB = createTestAccount("Snapshot Test B");

        // Current balances after all three transactions.
        insertTestBalance(accountA, "SGD", "1000", "750");
        insertTestBalance(accountB, "SGD", "500", "750");

        // Transaction before the accounting cutoff.
        insertCompletedTransaction(
                accountA,
                accountB,
                "200",
                LocalDateTime.of(2026, 11, 30, 23, 59, 59)
        );

        // Transaction exactly at the accounting cutoff.
        insertCompletedTransaction(
                accountA,
                accountB,
                "100",
                LocalDateTime.of(2026, 12, 1, 0, 0)
        );

        // Transaction after the accounting cutoff.
        insertCompletedTransaction(
                accountB,
                accountA,
                "50",
                LocalDateTime.of(2026, 12, 1, 0, 0, 10)
        );

        List<MonthlyBalanceSnapshotResponse> snapshots =
                monthlyBalanceSnapshotService
                        .createMonthlySnapshots(2026, 11);

        MonthlyBalanceSnapshotResponse snapshotA =
                snapshots.stream()
                        .filter(snapshot ->
                                accountA.equals(snapshot.getAccountId())
                                        && "SGD".equals(snapshot.getCurrencyCode()))
                        .findFirst()
                        .orElseThrow();

        MonthlyBalanceSnapshotResponse snapshotB =
                snapshots.stream()
                        .filter(snapshot ->
                                accountB.equals(snapshot.getAccountId())
                                        && "SGD".equals(snapshot.getCurrencyCode()))
                        .findFirst()
                        .orElseThrow();

        // Verify reconstructed November closing balances.
        assertEquals(
                0,
                new BigDecimal("800")
                        .compareTo(snapshotA.getClosingLedgerBalance())
        );

        assertEquals(
                0,
                new BigDecimal("800")
                        .compareTo(snapshotA.getClosingAvailableBalance())
        );

        assertEquals(
                0,
                new BigDecimal("700")
                        .compareTo(snapshotB.getClosingLedgerBalance())
        );

        assertEquals(
                0,
                new BigDecimal("700")
                        .compareTo(snapshotB.getClosingAvailableBalance())
        );

        // Verify that snapshot generation does not change live balances.
        BigDecimal currentBalanceA = jdbcTemplate.queryForObject(
                """
                SELECT ledger_balance
                FROM account_balances
                WHERE account_id = ?
                AND currency_code = 'SGD'
                """,
                BigDecimal.class,
                accountA
        );

        BigDecimal currentBalanceB = jdbcTemplate.queryForObject(
                """
                SELECT ledger_balance
                FROM account_balances
                WHERE account_id = ?
                AND currency_code = 'SGD'
                """,
                BigDecimal.class,
                accountB
        );

        assertEquals(
                0,
                new BigDecimal("750").compareTo(currentBalanceA)
        );

        assertEquals(
                0,
                new BigDecimal("750").compareTo(currentBalanceB)
        );

        // Verify that repeated requests return the same snapshots.
        List<MonthlyBalanceSnapshotResponse> repeatedSnapshots =
                monthlyBalanceSnapshotService
                        .createMonthlySnapshots(2026, 11);

        assertEquals(snapshots.size(), repeatedSnapshots.size());

        Long persistedCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM monthly_balance_snapshots
                WHERE snapshot_year = 2026
                AND snapshot_month = 11
                AND account_id IN (?, ?)
                """,
                Long.class,
                accountA,
                accountB
        );

        assertEquals(2L, persistedCount.longValue());
    }

    private Long createTestAccount(String accountName) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO accounts (
                    account_name,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?)
                RETURNING id
                """,
                Long.class,
                accountName,
                LocalDateTime.of(2026, 11, 1, 0, 0),
                LocalDateTime.of(2026, 11, 1, 0, 0)
        );
    }

    private void insertTestBalance(
            Long accountId,
            String currencyCode,
            String openingBalance,
            String currentBalance
    ) {

        jdbcTemplate.update(
                """
                INSERT INTO account_balances (
                    account_id,
                    currency_code,
                    opening_balance,
                    ledger_balance,
                    available_balance,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                accountId,
                currencyCode,
                new BigDecimal(openingBalance),
                new BigDecimal(currentBalance),
                new BigDecimal(currentBalance),
                LocalDateTime.of(2026, 11, 1, 0, 0),
                LocalDateTime.of(2026, 12, 1, 0, 0, 10)
        );
    }

    private void insertCompletedTransaction(
            Long senderAccountId,
            Long receiverAccountId,
            String amount,
            LocalDateTime transactionTime
    ) {

        jdbcTemplate.update(
                """
                INSERT INTO transactions (
                    event_id,
                    idempotency_key,
                    transaction_type,
                    sender_account_id,
                    receiver_account_id,
                    source_amount,
                    source_currency_code,
                    exchange_rate,
                    destination_amount,
                    destination_currency_code,
                    status,
                    retry_count,
                    created_at,
                    updated_at
                )
                VALUES (
                    ?, ?, 'TRANSFER', ?, ?, ?, 'SGD',
                    1, ?, 'SGD', 'COMPLETED', 0, ?, ?
                )
                """,
                UUID.randomUUID(),
                UUID.randomUUID(),
                senderAccountId,
                receiverAccountId,
                new BigDecimal(amount),
                new BigDecimal(amount),
                transactionTime,
                transactionTime
        );
    }
}
