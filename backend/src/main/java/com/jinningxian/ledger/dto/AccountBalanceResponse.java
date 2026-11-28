package com.jinningxian.ledger.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class AccountBalanceResponse {

    private String currencyCode;

    private BigDecimal openingBalance;

    private BigDecimal ledgerBalance;

    private BigDecimal availableBalance;

    private BigDecimal heldBalance;
}
