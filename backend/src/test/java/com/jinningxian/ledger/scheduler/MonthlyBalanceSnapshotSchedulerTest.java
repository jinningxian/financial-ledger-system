package com.jinningxian.ledger.scheduler;

import com.jinningxian.ledger.service.MonthlyBalanceSnapshotService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MonthlyBalanceSnapshotSchedulerTest {

    @Mock
    private MonthlyBalanceSnapshotService monthlyBalanceSnapshotService;

    private final ZoneId zoneId = ZoneId.of("Asia/Singapore");

    @Test
    void shouldGeneratePreviousMonthSnapshot() {

        Clock clock = createFixedClock(
                LocalDateTime.of(2026, 12, 1, 0, 0)
        );

        MonthlyBalanceSnapshotScheduler scheduler =
                new MonthlyBalanceSnapshotScheduler(
                        monthlyBalanceSnapshotService,
                        clock
                );

        when(monthlyBalanceSnapshotService.createMonthlySnapshots(2026, 11))
                .thenReturn(List.of());

        scheduler.generateMonthlyBalanceSnapshot();

        verify(monthlyBalanceSnapshotService)
                .createMonthlySnapshots(2026, 11);
    }

    @Test
    void shouldHandleYearBoundary() {

        Clock clock = createFixedClock(
                LocalDateTime.of(2027, 1, 1, 0, 0)
        );

        MonthlyBalanceSnapshotScheduler scheduler =
                new MonthlyBalanceSnapshotScheduler(
                        monthlyBalanceSnapshotService,
                        clock
                );

        when(monthlyBalanceSnapshotService.createMonthlySnapshots(2026, 12))
                .thenReturn(List.of());

        scheduler.generateMonthlyBalanceSnapshot();

        verify(monthlyBalanceSnapshotService)
                .createMonthlySnapshots(2026, 12);
    }

    @Test
    void shouldHandleSnapshotFailure() {

        Clock clock = createFixedClock(
                LocalDateTime.of(2026, 12, 1, 0, 0)
        );

        MonthlyBalanceSnapshotScheduler scheduler =
                new MonthlyBalanceSnapshotScheduler(
                        monthlyBalanceSnapshotService,
                        clock
                );

        when(monthlyBalanceSnapshotService.createMonthlySnapshots(2026, 11))
                .thenThrow(new RuntimeException("Database error"));

        assertDoesNotThrow(
                scheduler::generateMonthlyBalanceSnapshot
        );

        verify(monthlyBalanceSnapshotService)
                .createMonthlySnapshots(2026, 11);
    }

    private Clock createFixedClock(LocalDateTime dateTime) {

        return Clock.fixed(
                dateTime.atZone(zoneId).toInstant(),
                zoneId
        );
    }
}
