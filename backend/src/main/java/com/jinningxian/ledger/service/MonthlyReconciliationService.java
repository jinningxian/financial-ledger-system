package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.MonthlyReconciliationResponse;
import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.exception.TransferException;
import com.jinningxian.ledger.projection.MonthlyReconciliationProjection;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Service
public class MonthlyReconciliationService {

    private final Clock clock;

    private final AccountBalanceRepository accountBalanceRepository;

    public MonthlyReconciliationService(AccountBalanceRepository accountBalanceRepository,
                                        Clock clock) {
        this.accountBalanceRepository = accountBalanceRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<MonthlyReconciliationResponse> reconcileMonthly(Integer year, Integer month) {

        validatePeriod(year, month);

        YearMonth requestedMonth = YearMonth.of(year, month);
        YearMonth currentMonth = YearMonth.now(clock);

        if(requestedMonth.isAfter(currentMonth)){
            throw new TransferException(
                    ErrorCode.INVALID_REQUEST,
                    "Future months cannot be reconciled"
            );
        }

        LocalDateTime startDate = requestedMonth.atDay(1).atStartOfDay();
        LocalDateTime endDate = requestedMonth.plusMonths(1).atDay(1).atStartOfDay();

        boolean isCurrentMonth = requestedMonth.equals(currentMonth);

        return accountBalanceRepository.reconcileMonthly(startDate, endDate).stream()
                .map(project -> calculateReconciliation(
                        project, year, month, isCurrentMonth
                ))
                .toList();

    }


    private void validatePeriod(Integer year, Integer month) {
        if(year == null || month == null || month < 1 || month > 12 || year < 1 || year > 9999) {
            throw new TransferException(
                    ErrorCode.INVALID_REQUEST,
                    "Invalid reconciliation year and month"
            );
        }
    }

    private MonthlyReconciliationResponse calculateReconciliation(MonthlyReconciliationProjection projection,
                                                                  Integer year, Integer month,
                                                                  boolean isCurrentMonth) {
        MonthlyReconciliationResponse monthlyReconciliationResponse = new MonthlyReconciliationResponse();

        monthlyReconciliationResponse.setAccountId(projection.getAccountId());
        monthlyReconciliationResponse.setCurrencyCode(projection.getCurrencyCode());

        monthlyReconciliationResponse.setYear(year);
        monthlyReconciliationResponse.setMonth(month);

        monthlyReconciliationResponse.setMonthlyOpeningBalance(projection.getMonthlyOpeningBalance());
        monthlyReconciliationResponse.setMonthlyIncoming(projection.getMonthlyIncoming());
        monthlyReconciliationResponse.setMonthlyOutgoing(projection.getMonthlyOutgoing());
        monthlyReconciliationResponse.setExpectedClosingBalance(projection.getExpectedClosingBalance());

        BigDecimal actualClosingBalance;

        if(isCurrentMonth) {
            actualClosingBalance = projection.getCurrentLedgerBalance();
            monthlyReconciliationResponse.setReconciliationStatus("MONTH_TO_DATE");
        } else {
            actualClosingBalance = projection.getHistoricalClosingBalance();
            if(actualClosingBalance == null) {
                monthlyReconciliationResponse.setActualClosingBalance(null);
                monthlyReconciliationResponse.setDiscrepancy(null);
                monthlyReconciliationResponse.setConsistent(null);
                monthlyReconciliationResponse.setReconciliationStatus("HISTORICAL_ESTIMATE");
                return monthlyReconciliationResponse;
            }
            monthlyReconciliationResponse.setReconciliationStatus("MONTH_END_RECONSTRUCTED");
        }

        BigDecimal discrepancy = actualClosingBalance.subtract(projection.getExpectedClosingBalance());
        monthlyReconciliationResponse.setActualClosingBalance(actualClosingBalance);
        monthlyReconciliationResponse.setDiscrepancy(discrepancy);
        monthlyReconciliationResponse.setConsistent(discrepancy.compareTo(BigDecimal.ZERO) == 0);

        return  monthlyReconciliationResponse;
    }
}
