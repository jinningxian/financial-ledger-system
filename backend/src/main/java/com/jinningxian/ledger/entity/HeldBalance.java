package com.jinningxian.ledger.entity;

import com.jinningxian.ledger.enums.HeldBalanceStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "held_balance")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class HeldBalance {

    @Id
    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "sender_account_id", nullable = false)
    private Long  senderAccountId;

    @Column(name = "amount", nullable = false, precision = 28, scale = 8)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sender_currency_code", nullable = false, length = 3, columnDefinition="CHAR(3)")
    private String senderCurrencyCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private HeldBalanceStatus status;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
