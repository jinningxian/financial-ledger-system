package com.jinningxian.ledger.entity;

import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.enums.TransactionStatus;
import com.jinningxian.ledger.enums.TransactionType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "transactions",
uniqueConstraints = {
        @UniqueConstraint(name = "uq_transactions_idempotency_key" ,columnNames = "idempotency_key"),
        @UniqueConstraint(name = "uq_transactions_original_event_id" ,columnNames = "original_event_id")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Transaction {

    @Id
    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "idempotency_key", nullable = false)
    private UUID idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 20)
    private TransactionType transactionType;

    @Column(name = "original_event_id")
    private UUID originalEventId;

    @Column(name = "sender_account_id", nullable = false)
    private Long senderAccountId;

    @Column(name = "receiver_account_id", nullable = false)
    private Long receiverAccountId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "source_currency_code", nullable = false, length = 3, columnDefinition ="CHAR(3)")
    private String sourceCurrencyCode;

    @Column(name = "source_amount", nullable = false, precision = 28, scale = 8)
    private BigDecimal sourceAmount;

    @Column(name = "exchange_rate", nullable = false, precision = 28, scale = 12)
    private BigDecimal exchangeRate;

    @Column(name = "destination_amount", nullable = false, precision = 28, scale = 8)
    private BigDecimal destinationAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "destination_currency_code", nullable = false, length = 3, columnDefinition ="CHAR(3)")
    private String destinationCurrencyCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "error_code", length = 50)
    private ErrorCode errorCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TransactionStatus status;

    @Column(name = "retry_count", nullable = false)
    private Integer retryCount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

}
