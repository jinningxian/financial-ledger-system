package com.jinningxian.ledger.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "monthly_balance_snapshots")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MonthlyBalanceSnapshot {

    @EmbeddedId
    private MonthlyBalanceSnapshotId id;

    @Column(name = "closing_ledger_balance", nullable = false, precision = 28, scale = 8)
    private BigDecimal closingLedgerBalance;

    @Column(name = "closing_available_balance", nullable = false, precision = 28, scale = 8)
    private BigDecimal closingAvailableBalance;

    @Column(name = "snapshot_at", nullable = false)
    private LocalDateTime snapshotAt;
}
