package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.MonthlyReconciliationResponse;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.projection.MonthlyReconciliationProjection;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MonthlyReconciliationServiceTest {
    @Mock
    private AccountBalanceRepository accountBalanceRepository;

    private MonthlyReconciliationService monthlyReconciliationService;

    private final ZoneId zoneId = ZoneId.of("Asia/Singapore");

    @BeforeEach
    void setUp() {
        monthlyReconciliationService =
                new MonthlyReconciliationService(
                        accountBalanceRepository,
                        Clock.system(zoneId)
                );
    }

    @Test
    void shouldReconcileCurrentMonth() {

        YearMonth currentMonth = YearMonth.now();

        MonthlyReconciliationProjection projection = mock(MonthlyReconciliationProjection.class);

        when(projection.getExpectedClosingBalance()).thenReturn(new BigDecimal("4500"));

        when(projection.getCurrentLedgerBalance()).thenReturn(new BigDecimal("4500"));

        when(accountBalanceRepository.reconcileMonthly(currentMonth.atDay(1).atStartOfDay(),
                currentMonth.plusMonths(1).atDay(1).atStartOfDay()
        )).thenReturn(List.of(projection));

        List<MonthlyReconciliationResponse> result = monthlyReconciliationService.reconcileMonthly(currentMonth.getYear(), currentMonth.getMonthValue());

        assertEquals(1, result.size());

        MonthlyReconciliationResponse response = result.getFirst();

        assertTrue(response.getConsistent());
        assertEquals(0, response.getDiscrepancy().compareTo(BigDecimal.ZERO));

        assertEquals("MONTH_TO_DATE", response.getReconciliationStatus());
    }

    @Test
    void shouldDetectCurrentMonthDiscrepancy() {

        YearMonth currentMonth = YearMonth.now(zoneId);

        MonthlyReconciliationProjection projection =
                mock(MonthlyReconciliationProjection.class);

        when(projection.getExpectedClosingBalance())
                .thenReturn(new BigDecimal("4500"));

        when(projection.getCurrentLedgerBalance())
                .thenReturn(new BigDecimal("4600"));

        when(accountBalanceRepository.reconcileMonthly(
                currentMonth.atDay(1).atStartOfDay(),
                currentMonth.plusMonths(1).atDay(1).atStartOfDay()
        )).thenReturn(List.of(projection));

        MonthlyReconciliationResponse response =
                monthlyReconciliationService.reconcileMonthly(
                        currentMonth.getYear(),
                        currentMonth.getMonthValue()
                ).getFirst();

        assertFalse(response.getConsistent());

        assertEquals(0,
                response.getDiscrepancy()
                        .compareTo(new BigDecimal("100")));

        assertEquals("MONTH_TO_DATE",
                response.getReconciliationStatus());
    }

    @Test
    void shouldReconcileHistoricalMonth() {

        YearMonth previousMonth =
                YearMonth.now(zoneId).minusMonths(1);

        MonthlyReconciliationProjection projection =
                mock(MonthlyReconciliationProjection.class);

        when(projection.getExpectedClosingBalance())
                .thenReturn(new BigDecimal("4500"));

        when(projection.getHistoricalClosingBalance())
                .thenReturn(new BigDecimal("4500"));

        when(accountBalanceRepository.reconcileMonthly(
                previousMonth.atDay(1).atStartOfDay(),
                previousMonth.plusMonths(1).atDay(1).atStartOfDay()
        )).thenReturn(List.of(projection));

        MonthlyReconciliationResponse response =
                monthlyReconciliationService.reconcileMonthly(
                        previousMonth.getYear(),
                        previousMonth.getMonthValue()
                ).getFirst();

        assertTrue(response.getConsistent());

        assertEquals(0,
                response.getDiscrepancy().compareTo(BigDecimal.ZERO));

        assertEquals("MONTH_END_RECONSTRUCTED",
                response.getReconciliationStatus());

        verify(projection, never()).getCurrentLedgerBalance();
    }

    @Test
    void shouldDetectHistoricalDiscrepancy() {

        YearMonth previousMonth =
                YearMonth.now(zoneId).minusMonths(1);

        MonthlyReconciliationProjection projection =
                mock(MonthlyReconciliationProjection.class);

        when(projection.getExpectedClosingBalance())
                .thenReturn(new BigDecimal("4500"));

        when(projection.getHistoricalClosingBalance())
                .thenReturn(new BigDecimal("4400"));

        when(accountBalanceRepository.reconcileMonthly(
                previousMonth.atDay(1).atStartOfDay(),
                previousMonth.plusMonths(1).atDay(1).atStartOfDay()
        )).thenReturn(List.of(projection));

        MonthlyReconciliationResponse response =
                monthlyReconciliationService.reconcileMonthly(
                        previousMonth.getYear(),
                        previousMonth.getMonthValue()
                ).getFirst();

        assertFalse(response.getConsistent());

        assertEquals(0,
                response.getDiscrepancy()
                        .compareTo(new BigDecimal("-100")));

        assertEquals("MONTH_END_RECONSTRUCTED",
                response.getReconciliationStatus());
    }

    @Test
    void shouldReturnHistoricalEstimateWithoutSnapshot() {

        YearMonth previousMonth =
                YearMonth.now(zoneId).minusMonths(1);

        MonthlyReconciliationProjection projection =
                mock(MonthlyReconciliationProjection.class);

        when(projection.getExpectedClosingBalance())
                .thenReturn(new BigDecimal("4500"));

        when(projection.getHistoricalClosingBalance())
                .thenReturn(null);

        when(accountBalanceRepository.reconcileMonthly(
                previousMonth.atDay(1).atStartOfDay(),
                previousMonth.plusMonths(1).atDay(1).atStartOfDay()
        )).thenReturn(List.of(projection));

        MonthlyReconciliationResponse response =
                monthlyReconciliationService.reconcileMonthly(
                        previousMonth.getYear(),
                        previousMonth.getMonthValue()
                ).getFirst();

        assertNull(response.getActualClosingBalance());

        assertNull(response.getDiscrepancy());

        assertNull(response.getConsistent());

        assertEquals("HISTORICAL_ESTIMATE",
                response.getReconciliationStatus());
    }


    @Test
    void shouldRejectInvalidMonth() {

        TransferException exception = assertThrows(
                TransferException.class, () -> monthlyReconciliationService.reconcileMonthly(2026, 13));

        assertEquals(ErrorCode.INVALID_REQUEST, exception.getErrorCode());

        verifyNoInteractions(accountBalanceRepository);
    }


    @Test
    void shouldRejectFutureMonth() {

        YearMonth futureMonth =
                YearMonth.now(zoneId).plusMonths(1);

        TransferException exception = assertThrows(
                TransferException.class,
                () -> monthlyReconciliationService.reconcileMonthly(
                        futureMonth.getYear(),
                        futureMonth.getMonthValue()
                )
        );

        assertEquals(ErrorCode.INVALID_REQUEST,
                exception.getErrorCode());

        verifyNoInteractions(accountBalanceRepository);
    }
}
