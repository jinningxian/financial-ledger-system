package com.jinningxian.ledger.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class LedgerVerificationResponse {

    private Long accountId;

    private String currencyCode;

    private BigDecimal openingBalance;

    private BigDecimal totalIncoming;

    private BigDecimal totalOutgoing;

    private BigDecimal totalHeld;

    private BigDecimal availableBalance;

    private BigDecimal ledgerBalance;

    private BigDecimal expectedLedgerBalance;

    private BigDecimal expectedAvailableBalance;

    private BigDecimal ledgerDiscrepancy;

    private BigDecimal availableDiscrepancy;

    private boolean consistent;
}
