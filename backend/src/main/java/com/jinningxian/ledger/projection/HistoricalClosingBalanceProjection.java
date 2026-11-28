package com.jinningxian.ledger.projection;

import java.math.BigDecimal;

public interface HistoricalClosingBalanceProjection {

    Long getAccountId();

    String getCurrencyCode();

    BigDecimal getClosingLedgerBalance();

    BigDecimal getClosingAvailableBalance();

}
