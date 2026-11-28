package com.jinningxian.ledger.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class MonthlyReconciliationResponse {

    private Long accountId;

    private String currencyCode;

    private Integer year;

    private Integer month;

    private BigDecimal monthlyOpeningBalance;

    private BigDecimal monthlyIncoming;

    private BigDecimal monthlyOutgoing;

    private BigDecimal expectedClosingBalance;

    private BigDecimal actualClosingBalance;

    private BigDecimal discrepancy;

    private Boolean consistent;

    private String reconciliationStatus;

}
