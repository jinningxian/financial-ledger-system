package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.MonthlyBalanceSnapshotResponse;
import com.jinningxian.ledger.entity.MonthlyBalanceSnapshot;
import com.jinningxian.ledger.entity.MonthlyBalanceSnapshotId;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.projection.HistoricalClosingBalanceProjection;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import com.jinningxian.ledger.repository.MonthlyBalanceSnapshotRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Service
public class MonthlyBalanceSnapshotService {

    private final Clock clock;

    private final AccountBalanceRepository accountBalanceRepository;

    private final MonthlyBalanceSnapshotRepository monthlyBalanceSnapshotRepository;

    public MonthlyBalanceSnapshotService(AccountBalanceRepository accountBalanceRepository,
                                         MonthlyBalanceSnapshotRepository monthlyBalanceSnapshotRepository,
                                         Clock clock) {
        this.accountBalanceRepository = accountBalanceRepository;
        this.monthlyBalanceSnapshotRepository = monthlyBalanceSnapshotRepository;
        this.clock = clock;
    }

    @Transactional
    public List<MonthlyBalanceSnapshotResponse> createMonthlySnapshots(
            Integer year, Integer month) {

        validatePeriod(year, month);

        LocalDateTime cutoff = YearMonth.of(year, month)
                .plusMonths(1)
                .atDay(1)
                .atStartOfDay();

        validateSnapshotCutoff(cutoff, LocalDateTime.now(clock));

        // First check: avoid unnecessary table locking.
        List<MonthlyBalanceSnapshot> existingSnapshots =
                monthlyBalanceSnapshotRepository
                        .findAllById_SnapshotYearAndId_SnapshotMonth(
                                year, month
                        );

        if (!existingSnapshots.isEmpty()) {
            return existingSnapshots.stream()
                    .map(this::mapToSnapshotResponse)
                    .toList();
        }

        // Prevent concurrent balance modifications.
        accountBalanceRepository.lockAccountBalanceForSnapshot();

        // Second check: another transaction may have created the snapshots.
        existingSnapshots = monthlyBalanceSnapshotRepository
                .findAllById_SnapshotYearAndId_SnapshotMonth(
                        year, month
                );

        if (!existingSnapshots.isEmpty()) {
            return existingSnapshots.stream()
                    .map(this::mapToSnapshotResponse)
                    .toList();
        }

        LocalDateTime snapshotAt = LocalDateTime.now(clock);

        // Reconstruct historical balances at the accounting cutoff.
        List<HistoricalClosingBalanceProjection> accountBalances =
                accountBalanceRepository.findClosingBalancesAsOf(cutoff);

        List<MonthlyBalanceSnapshot> snapshots = accountBalances.stream()
                .map(balance -> createSnapshot(
                        balance,
                        year,
                        month,
                        snapshotAt
                ))
                .toList();

        return monthlyBalanceSnapshotRepository
                .saveAllAndFlush(snapshots)
                .stream()
                .map(this::mapToSnapshotResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MonthlyBalanceSnapshotResponse> getMonthlySnapshots(Integer year, Integer month) {
        validatePeriod(year, month);

        return monthlyBalanceSnapshotRepository
                .findAllById_SnapshotYearAndId_SnapshotMonth(year, month)
                .stream().map(this::mapToSnapshotResponse).toList();
    }

    private void validatePeriod(Integer year, Integer month) {
        if(year == null || month == null || month < 1 || month > 12 || year < 1 || year > 9999) {
            throw new TransferException(
                    ErrorCode.INVALID_REQUEST,
                    "Invalid snapshot year and month"
            );
        }
    }

    private void validateSnapshotCutoff(LocalDateTime cutoff, LocalDateTime snapshotAt) {
        if(snapshotAt.isBefore(cutoff)) {
            throw new TransferException(
                    ErrorCode.INVALID_REQUEST,
                    "Snapshot cannot be created before the month has ended"
            );
        }
    }

    private MonthlyBalanceSnapshot createSnapshot(
            HistoricalClosingBalanceProjection accountBalance,
            Integer year,
            Integer month,
            LocalDateTime snapshotAt
    ) {
        MonthlyBalanceSnapshotId monthlyBalanceSnapshotId = new MonthlyBalanceSnapshotId();
        monthlyBalanceSnapshotId.setAccountId(accountBalance.getAccountId());
        monthlyBalanceSnapshotId.setCurrencyCode(accountBalance.getCurrencyCode());
        monthlyBalanceSnapshotId.setSnapshotYear(year);
        monthlyBalanceSnapshotId.setSnapshotMonth(month);
        MonthlyBalanceSnapshot monthlyBalanceSnapshot = new MonthlyBalanceSnapshot();
        monthlyBalanceSnapshot.setId(monthlyBalanceSnapshotId);
        monthlyBalanceSnapshot.setClosingLedgerBalance(accountBalance.getClosingLedgerBalance());
        monthlyBalanceSnapshot.setClosingAvailableBalance(accountBalance.getClosingAvailableBalance());

        monthlyBalanceSnapshot.setSnapshotAt(snapshotAt);

        return monthlyBalanceSnapshot;
    }

    private MonthlyBalanceSnapshotResponse mapToSnapshotResponse(MonthlyBalanceSnapshot monthlyBalanceSnapshot) {

        MonthlyBalanceSnapshotResponse monthlyBalanceSnapshotResponse = new MonthlyBalanceSnapshotResponse();

        monthlyBalanceSnapshotResponse.setAccountId(monthlyBalanceSnapshot.getId().getAccountId());
        monthlyBalanceSnapshotResponse.setCurrencyCode(monthlyBalanceSnapshot.getId().getCurrencyCode());
        monthlyBalanceSnapshotResponse.setSnapshotYear(monthlyBalanceSnapshot.getId().getSnapshotYear());
        monthlyBalanceSnapshotResponse.setSnapshotMonth(monthlyBalanceSnapshot.getId().getSnapshotMonth());
        monthlyBalanceSnapshotResponse.setClosingLedgerBalance(monthlyBalanceSnapshot.getClosingLedgerBalance());
        monthlyBalanceSnapshotResponse.setClosingAvailableBalance(monthlyBalanceSnapshot.getClosingAvailableBalance());
        monthlyBalanceSnapshotResponse.setSnapshotAt(monthlyBalanceSnapshot.getSnapshotAt());

        return monthlyBalanceSnapshotResponse;
    }

}
