package com.jinningxian.ledger.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "account_balances")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AccountBalance {
    @EmbeddedId
    private AccountBalanceId id;

    @Column(name="opening_balance", nullable = false, precision = 28, scale = 8)
    private BigDecimal openingBalance;

    @Column(name="ledger_balance", nullable = false, precision = 28, scale = 8)
    private BigDecimal ledgerBalance;

    @Column(name="available_balance", nullable = false, precision = 28, scale = 8)
    private BigDecimal availableBalance;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
