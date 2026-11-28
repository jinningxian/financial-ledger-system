package com.jinningxian.ledger.mapper;

import com.jinningxian.ledger.dto.TransactionResponse;
import com.jinningxian.ledger.entity.Transaction;

public class TransactionMapper {

    public static TransactionResponse toTransactionResponse(Transaction transaction) {
        TransactionResponse transactionResponse = new TransactionResponse();

        transactionResponse.setEventId(transaction.getEventId());

        transactionResponse.setSenderAccountId(transaction.getSenderAccountId());
        transactionResponse.setReceiverAccountId(transaction.getReceiverAccountId());

        transactionResponse.setSourceAmount(transaction.getSourceAmount());
        transactionResponse.setDestinationAmount(transaction.getDestinationAmount());

        transactionResponse.setSourceCurrencyCode(transaction.getSourceCurrencyCode());
        transactionResponse.setDestinationCurrencyCode(transaction.getDestinationCurrencyCode());

        transactionResponse.setExchangeRate(transaction.getExchangeRate());

        transactionResponse.setStatus(transaction.getStatus());
        transactionResponse.setErrorCode(transaction.getErrorCode());
        transactionResponse.setRetryCount(transaction.getRetryCount());

        transactionResponse.setCreatedAt(transaction.getCreatedAt());
        transactionResponse.setUpdatedAt(transaction.getUpdatedAt());

        transactionResponse.setTransactionType(transaction.getTransactionType());
        transactionResponse.setOriginalEventId(transaction.getOriginalEventId());

        return transactionResponse;
    }
}
