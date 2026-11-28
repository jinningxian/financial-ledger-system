package com.jinningxian.ledger.dto;

import com.jinningxian.ledger.enums.ErrorCode;
import com.jinningxian.ledger.enums.TransactionStatus;
import com.jinningxian.ledger.enums.TransactionType;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Data
public class TransactionResponse {

    private UUID eventId;

    private TransactionType transactionType;

    private UUID originalEventId;

    private Long senderAccountId;
    private Long receiverAccountId;

    private BigDecimal sourceAmount;
    private String sourceCurrencyCode;

    private BigDecimal exchangeRate;

    private BigDecimal destinationAmount;
    private String destinationCurrencyCode;

    private TransactionStatus status;

    private ErrorCode errorCode;
    private Integer retryCount;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
