package com.jinningxian.ledger.projection;


import java.math.BigDecimal;

public interface MonthlyReconciliationProjection {

    Long getAccountId();

    String getCurrencyCode();

    BigDecimal getMonthlyOpeningBalance();

    BigDecimal getMonthlyIncoming();

    BigDecimal getMonthlyOutgoing();

    BigDecimal getExpectedClosingBalance();

    BigDecimal getCurrentLedgerBalance();

    BigDecimal getHistoricalClosingBalance();

}
