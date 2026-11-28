package com.jinningxian.ledger.scheduler;

import com.jinningxian.ledger.dto.MonthlyBalanceSnapshotResponse;
import com.jinningxian.ledger.service.MonthlyBalanceSnapshotService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.YearMonth;
import java.util.List;

@Component
@Slf4j
public class MonthlyBalanceSnapshotScheduler {

    private final Clock clock;

    private final MonthlyBalanceSnapshotService monthlyBalanceSnapshotService;

    public MonthlyBalanceSnapshotScheduler(MonthlyBalanceSnapshotService monthlyBalanceSnapshotService,
                                           Clock clock) {
        this.monthlyBalanceSnapshotService = monthlyBalanceSnapshotService;
        this.clock = clock;
    }

    @Scheduled(cron="${ledger.reconciliation.snapshot-cron}", zone = "${ledger.reconciliation.timezone}")
    public void generateMonthlyBalanceSnapshot() {
        YearMonth previousMonth = YearMonth.now(clock).minusMonths(1);

        Integer year = previousMonth.getYear();
        Integer month = previousMonth.getMonthValue();

        log.info("Start monthly balance snapshot for {} ", previousMonth);

        try{
            List<MonthlyBalanceSnapshotResponse> snapshots
                    = monthlyBalanceSnapshotService.createMonthlySnapshots(year, month);

            log.info("Monthly snapshot request complete for {}, snapshot count: {}", previousMonth, snapshots.size());

        }catch (Exception e){
            log.error("Failed to create monthly balance snapshot for {} ", previousMonth, e);
        }
    }

}
