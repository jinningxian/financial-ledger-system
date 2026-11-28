
package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.MonthlyBalanceSnapshotResponse;
import com.jinningxian.ledger.entity.MonthlyBalanceSnapshot;
import com.jinningxian.ledger.entity.MonthlyBalanceSnapshotId;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.projection.HistoricalClosingBalanceProjection;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import com.jinningxian.ledger.repository.MonthlyBalanceSnapshotRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MonthlyBalanceSnapshotServiceTest {

    @Mock
    private AccountBalanceRepository accountBalanceRepository;

    @Mock
    private MonthlyBalanceSnapshotRepository monthlyBalanceSnapshotRepository;

    private MonthlyBalanceSnapshotService monthlyBalanceSnapshotService;

    private final ZoneId zoneId = ZoneId.of("Asia/Singapore");

    private static final LocalDateTime CUTOFF =
            LocalDateTime.of(2026, 12, 1, 0, 0);

    @BeforeEach
    void setUp() {
        initializeService(
                LocalDateTime.of(2026, 12, 1, 0, 0, 30)
        );
    }

    private void initializeService(LocalDateTime dateTime) {
        Clock clock = Clock.fixed(
                dateTime.atZone(zoneId).toInstant(),
                zoneId);

        monthlyBalanceSnapshotService =
                new MonthlyBalanceSnapshotService(
                        accountBalanceRepository,
                        monthlyBalanceSnapshotRepository,
                        clock
                );
    }

    @Test
    void shouldCreateMonthlySnapshots() {

        HistoricalClosingBalanceProjection accountBalance = createHistoricalClosingBalance();

        when(monthlyBalanceSnapshotRepository
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11))
                .thenReturn(List.of());
        when(accountBalanceRepository.findClosingBalancesAsOf(CUTOFF))
                .thenReturn(List.of(accountBalance));
        when(monthlyBalanceSnapshotRepository.saveAllAndFlush(anyList()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        List<MonthlyBalanceSnapshotResponse> result = monthlyBalanceSnapshotService.createMonthlySnapshots(2026, 11);

        assertEquals(1, result.size());

        MonthlyBalanceSnapshotResponse response = result.getFirst();

        assertEquals(1L, response.getAccountId());
        assertEquals("SGD", response.getCurrencyCode());
        assertEquals(2026, response.getSnapshotYear());
        assertEquals(11, response.getSnapshotMonth());
        assertEquals(new BigDecimal("4500"), response.getClosingLedgerBalance());
        assertEquals(new BigDecimal("4400"), response.getClosingAvailableBalance());
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0, 30),
                response.getSnapshotAt());

        InOrder inOrder = inOrder(accountBalanceRepository, monthlyBalanceSnapshotRepository);
        inOrder.verify(monthlyBalanceSnapshotRepository)
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11);
        inOrder.verify(accountBalanceRepository).lockAccountBalanceForSnapshot();
        inOrder.verify(monthlyBalanceSnapshotRepository).findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11);
        inOrder.verify(accountBalanceRepository).findClosingBalancesAsOf(CUTOFF);

        inOrder.verify(monthlyBalanceSnapshotRepository).saveAllAndFlush(anyList());

        inOrder.verifyNoMoreInteractions();
    }

    @Test
    void shouldReturnExistingSnapshots() {

        initializeService(LocalDateTime.of(2026, 12, 5, 12, 0));
        MonthlyBalanceSnapshot existingSnapshot = createExistingSnapshot();
        when(monthlyBalanceSnapshotRepository
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11))
                .thenReturn(List.of(existingSnapshot));

        List<MonthlyBalanceSnapshotResponse> result = monthlyBalanceSnapshotService
                .createMonthlySnapshots(2026, 11);

        assertEquals(1, result.size());
        assertEquals(new BigDecimal("4500"),
                result.getFirst().getClosingLedgerBalance()
        );

        verifyNoInteractions(accountBalanceRepository);
        verify(monthlyBalanceSnapshotRepository, times(1))
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11);
        verify(monthlyBalanceSnapshotRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    void shouldReturnSnapshotCreatedByAnotherRequest() {

        MonthlyBalanceSnapshot existingSnapshot = createExistingSnapshot();
        when(monthlyBalanceSnapshotRepository
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11))
                .thenReturn(List.of(), List.of(existingSnapshot));

        List<MonthlyBalanceSnapshotResponse> result = monthlyBalanceSnapshotService
                .createMonthlySnapshots(2026, 11);

        assertEquals(1, result.size());
        assertEquals(new BigDecimal("4500"), result.getFirst().getClosingLedgerBalance());

        InOrder inOrder = inOrder(accountBalanceRepository, monthlyBalanceSnapshotRepository);
        inOrder.verify(monthlyBalanceSnapshotRepository)
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11);
        inOrder.verify(accountBalanceRepository).lockAccountBalanceForSnapshot();
        inOrder.verify(monthlyBalanceSnapshotRepository)
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11);
        verify(accountBalanceRepository, never()).findClosingBalancesAsOf(any(LocalDateTime.class));
        verify(monthlyBalanceSnapshotRepository, never()).saveAllAndFlush(anyList());

        inOrder.verifyNoMoreInteractions();
    }

    @Test
    void shouldRejectBeforeMonthEnd() {

        initializeService(LocalDateTime.of(2026, 11, 30, 23, 59, 59));
        TransferException exception = assertThrows(TransferException.class,
                () -> monthlyBalanceSnapshotService.createMonthlySnapshots(2026, 11));
        assertEquals(ErrorCode.INVALID_REQUEST, exception.getErrorCode());
        verifyNoInteractions(accountBalanceRepository, monthlyBalanceSnapshotRepository);
    }

    @Test
    void shouldAllowDelayedSnapshotCreation() {

        LocalDateTime delayedSnapshotTime =
                LocalDateTime.of(2026, 12, 5, 12, 0);

        initializeService(delayedSnapshotTime);
        HistoricalClosingBalanceProjection accountBalance = createHistoricalClosingBalance();
        when(monthlyBalanceSnapshotRepository.findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11))
                .thenReturn(List.of());
        when(accountBalanceRepository.findClosingBalancesAsOf(CUTOFF))
                .thenReturn(List.of(accountBalance));
        when(monthlyBalanceSnapshotRepository.saveAllAndFlush(anyList()))
                .thenAnswer(invocation
                        -> invocation.getArgument(0));
        List<MonthlyBalanceSnapshotResponse> result = monthlyBalanceSnapshotService
                .createMonthlySnapshots(2026, 11);

        assertEquals(1, result.size());
        MonthlyBalanceSnapshotResponse response = result.getFirst();

        assertEquals(2026, response.getSnapshotYear());
        assertEquals(11, response.getSnapshotMonth());
        assertEquals(new BigDecimal("4500"), response.getClosingLedgerBalance());
        assertEquals(new BigDecimal("4400"), response.getClosingAvailableBalance());
        assertEquals(delayedSnapshotTime, response.getSnapshotAt());

        verify(accountBalanceRepository).findClosingBalancesAsOf(CUTOFF);
        verify(accountBalanceRepository).lockAccountBalanceForSnapshot();
        verify(monthlyBalanceSnapshotRepository, times(2))
                .findAllById_SnapshotYearAndId_SnapshotMonth(2026, 11);

        verify(monthlyBalanceSnapshotRepository).saveAllAndFlush(anyList());
    }

    @Test
    void shouldRejectInvalidPeriod() {

        TransferException exception = assertThrows(TransferException.class, ()
                -> monthlyBalanceSnapshotService.createMonthlySnapshots(2026, 13)
        );
        assertEquals(ErrorCode.INVALID_REQUEST, exception.getErrorCode());
        verifyNoInteractions(accountBalanceRepository, monthlyBalanceSnapshotRepository);
    }

    @Test
    void shouldGetMonthlySnapshots() {

        MonthlyBalanceSnapshot existingSnapshot = createExistingSnapshot();

        when(monthlyBalanceSnapshotRepository.findAllById_SnapshotYearAndId_SnapshotMonth(
                2026, 11)).thenReturn(List.of(existingSnapshot));

        List<MonthlyBalanceSnapshotResponse> result = monthlyBalanceSnapshotService
                .getMonthlySnapshots(2026, 11);

        assertEquals(1, result.size());
        assertEquals(1L, result.getFirst().getAccountId());
        assertEquals("SGD", result.getFirst().getCurrencyCode());
        assertEquals(new BigDecimal("4500"), result.getFirst().getClosingLedgerBalance());
        verifyNoInteractions(accountBalanceRepository);
        verify(monthlyBalanceSnapshotRepository, never()).saveAllAndFlush(anyList());
    }

    private HistoricalClosingBalanceProjection createHistoricalClosingBalance() {
        HistoricalClosingBalanceProjection projection = mock(HistoricalClosingBalanceProjection.class);
        when(projection.getAccountId()).thenReturn(1L);
        when(projection.getCurrencyCode()).thenReturn("SGD");
        when(projection.getClosingLedgerBalance()).thenReturn(new BigDecimal("4500"));
        when(projection.getClosingAvailableBalance()).thenReturn(new BigDecimal("4400"));
        return projection;
    }

    private MonthlyBalanceSnapshot createExistingSnapshot() {

        MonthlyBalanceSnapshotId snapshotId = new MonthlyBalanceSnapshotId();

        snapshotId.setAccountId(1L);
        snapshotId.setCurrencyCode("SGD");
        snapshotId.setSnapshotYear(2026);
        snapshotId.setSnapshotMonth(11);
        MonthlyBalanceSnapshot snapshot = new MonthlyBalanceSnapshot();
        snapshot.setId(snapshotId);
        snapshot.setClosingLedgerBalance(new BigDecimal("4500"));
        snapshot.setClosingAvailableBalance(new BigDecimal("4400"));
        snapshot.setSnapshotAt(LocalDateTime.of(2026, 12, 1, 0, 0, 30));

        return snapshot;
    }
}
