package com.jinningxian.ledger.projection;

import java.math.BigDecimal;

public interface LedgerVerificationProjection {

    Long getAccountId();

    String getCurrencyCode();

    BigDecimal getOpeningBalance();

    BigDecimal getLedgerBalance();

    BigDecimal getAvailableBalance();

    BigDecimal getExpectedLedgerBalance();

    BigDecimal getExpectedAvailableBalance();

    BigDecimal getTotalIncoming();

    BigDecimal getTotalOutgoing();

    BigDecimal getTotalHeld();

}
