package com.jinningxian.ledger.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MonthlyBalanceSnapshotResponse {

    private Long accountId;

    private String currencyCode;

    private Integer snapshotYear;

    private Integer snapshotMonth;

    private BigDecimal closingLedgerBalance;

    private BigDecimal closingAvailableBalance;

    private LocalDateTime snapshotAt;

}
